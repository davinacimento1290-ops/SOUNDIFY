"""Isolated SoulX-Singer-SVC runtime adapter.

This adapter implements the upstream audio-to-audio voice-conversion path.
It does not translate lyrics: SVC preserves the source lyrics and melody.
The caller must provide an authorized clean reference-vocal recording.
"""
from __future__ import annotations

import os
import subprocess
import sys
from pathlib import Path
from typing import Sequence


class SoulXRuntimeError(RuntimeError):
    """Raised when the local SoulX runtime cannot complete a conversion."""


def _required_file(path: Path, label: str) -> Path:
    if not path.is_file():
        raise SoulXRuntimeError(f"{label} não encontrado: {path}")
    return path


def _run(command: Sequence[str], *, cwd: Path, timeout: int) -> None:
    try:
        result = subprocess.run(
            list(command),
            cwd=str(cwd),
            env={**os.environ, "PYTHONPATH": str(cwd) + os.pathsep + os.environ.get("PYTHONPATH", "")},
            check=False,
            capture_output=True,
            text=True,
            timeout=timeout,
        )
    except subprocess.TimeoutExpired as exc:
        raise SoulXRuntimeError("O processamento SoulX excedeu o tempo máximo.") from exc
    except OSError as exc:
        raise SoulXRuntimeError("Não foi possível iniciar o runtime SoulX.") from exc
    if result.returncode != 0:
        detail = (result.stderr or result.stdout or "erro sem detalhes")[-4000:]
        raise SoulXRuntimeError(f"Etapa SoulX falhou (código {result.returncode}): {detail}")


def _mix_with_accompaniment(vocal_path: Path, accompaniment_path: Path, output_path: Path) -> Path:
    """Mix the converted lead vocal back with the source song accompaniment."""
    try:
        import librosa
        import numpy as np
        import soundfile as sf
    except ImportError as exc:
        raise SoulXRuntimeError("Dependências de áudio do ambiente SoulX não estão instaladas.") from exc

    vocal, sample_rate = sf.read(str(vocal_path), dtype="float32", always_2d=False)
    accompaniment, accompaniment_rate = sf.read(
        str(accompaniment_path), dtype="float32", always_2d=False
    )
    if vocal.ndim > 1:
        vocal = np.mean(vocal, axis=1)
    if accompaniment.ndim > 1:
        accompaniment = np.mean(accompaniment, axis=1)
    if accompaniment_rate != sample_rate:
        accompaniment = librosa.resample(
            accompaniment, orig_sr=accompaniment_rate, target_sr=sample_rate
        )

    # Keep the converted vocal duration authoritative; pad or trim the backing
    # track rather than silently changing the timing of the generated vocal.
    if len(accompaniment) < len(vocal):
        accompaniment = np.pad(accompaniment, (0, len(vocal) - len(accompaniment)))
    else:
        accompaniment = accompaniment[:len(vocal)]

    mixed = vocal + (0.78 * accompaniment)
    peak = float(np.max(np.abs(mixed))) if mixed.size else 0.0
    if peak > 0.98:
        mixed = mixed * (0.98 / peak)
    output_path.parent.mkdir(parents=True, exist_ok=True)
    sf.write(str(output_path), mixed, sample_rate, subtype="PCM_16")
    return output_path


def run_voice_conversion(
    *,
    reference_audio: Path,
    source_audio: Path,
    workspace: Path,
    language: str = "English",
    device: str = "cuda",
    timeout_seconds: int = 7200,
) -> Path:
    """Convert source singing to the authorized reference voice using upstream SVC.

    Expected runtime layout is the official SoulX-Singer repository with both
    pretrained model repositories downloaded under pretrained_models/.
    """
    if device != "cuda":
        raise SoulXRuntimeError("O runtime de produção exige CUDA; CPU não está habilitada.")
    root = Path(os.environ.get("SOULX_ROOT", "/opt/SoulX-Singer")).resolve()
    reference_audio = _required_file(Path(reference_audio).resolve(), "Áudio de referência")
    source_audio = _required_file(Path(source_audio).resolve(), "Áudio de origem")
    if not (root / "cli" / "inference_svc.py").is_file():
        raise SoulXRuntimeError("Código oficial SoulX-Singer não instalado em SOULX_ROOT.")
    _required_file(root / "pretrained_models/SoulX-Singer/model-svc.pt", "Modelo SoulX-Singer-SVC")
    _required_file(root / "soulxsinger/config/soulxsinger.yaml", "Configuração SoulX")
    _required_file(root / "pretrained_models/SoulX-Singer-Preprocess/rmvpe/rmvpe.pt", "Modelo RMVPE")

    workspace = Path(workspace).resolve()
    prompt_dir = workspace / "prompt"
    source_dir = workspace / "source"
    output_dir = workspace / "output"
    for directory in (prompt_dir, source_dir, output_dir):
        directory.mkdir(parents=True, exist_ok=True)

    prompt_name = prompt_dir / "reference"
    source_name = source_dir / "source"
    python = sys.executable
    common = [
        python, "-m", "preprocess.pipeline",
        "--language", language,
        "--device", device,
        "--vocal_sep", "False",
        "--max_merge_duration", "60000",
        "--midi_transcribe", "False",
    ]

    # The reference must be a clean vocal. The source may be a full mix, so
    # separation is enabled for it to obtain a vocal track and F0 contour.
    _run(
        [*common, "--audio_path", str(reference_audio), "--save_dir", str(prompt_name)],
        cwd=root,
        timeout=timeout_seconds,
    )
    source_command = list(common)
    source_command[source_command.index("--vocal_sep") + 1] = "True"
    _run(
        [*source_command, "--audio_path", str(source_audio), "--save_dir", str(source_name)],
        cwd=root,
        timeout=timeout_seconds,
    )

    prompt_wav = _required_file(prompt_name / "vocal.wav", "Vocal de referência processado")
    source_wav = _required_file(source_name / "vocal.wav", "Vocal de origem processado")
    prompt_f0 = _required_file(prompt_name / "vocal_f0.npy", "F0 de referência")
    source_f0 = _required_file(source_name / "vocal_f0.npy", "F0 de origem")

    config = root / "soulxsinger/config/soulxsinger.yaml"
    model = root / "pretrained_models/SoulX-Singer/model-svc.pt"
    _run(
        [
            python, "-m", "cli.inference_svc",
            "--device", device,
            "--model_path", str(model),
            "--config", str(config),
            "--prompt_wav_path", str(prompt_wav),
            "--target_wav_path", str(source_wav),
            "--prompt_f0_path", str(prompt_f0),
            "--target_f0_path", str(source_f0),
            "--save_dir", str(output_dir),
            "--auto_shift",
            "--pitch_shift", "0",
            "--fp16",
        ],
        cwd=root,
        timeout=timeout_seconds,
    )
    converted_vocal = _required_file(output_dir / "generated.wav", "Vocal convertido SoulX")
    accompaniment = _required_file(source_name / "acc.wav", "Acompanhamento instrumental")
    mixed_output = _mix_with_accompaniment(
        converted_vocal, accompaniment, output_dir / "generated_mix.wav"
    )
    return _required_file(mixed_output, "Áudio final mixado")
