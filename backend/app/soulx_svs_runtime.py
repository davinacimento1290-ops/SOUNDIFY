"""SoulX-Singer SVS pipeline for translated singing.

This is deliberately separate from SoulX-Singer-SVC. It preprocesses source
music and a target-language voice prompt, replaces source lyric annotations
with translated English syllables while retaining the extracted score contour,
then calls the official SVS inference entry point.

Automatic lyric-to-note alignment is a draft and must be reviewed before
publishing. The upstream phoneme inventory currently has no Portuguese G2P.
"""
from __future__ import annotations

import json
import os
import re
from pathlib import Path
from typing import Any, Sequence

from app.soulx_runtime import SoulXRuntimeError, _mix_with_accompaniment, _required_file, _run


class SoulXSVSError(RuntimeError):
    """Raised when translated singing cannot be prepared safely."""


SUPPORTED_TARGETS = {"en": "English"}
_WORDS = re.compile(r"[A-Za-z]+(?:'[A-Za-z]+)?")
_VOWELS = {
    "AA", "AE", "AH", "AO", "AW", "AY", "EH", "ER", "EY",
    "IH", "IY", "OW", "OY", "UH", "UW",
}


def _english_syllables(text: str) -> list[tuple[str, str]]:
    """Return (display label, SoulX English phoneme token) syllables."""
    try:
        from g2p_en import G2p
    except ImportError as exc:
        raise SoulXSVSError("O pacote g2p_en não está instalado no ambiente SoulX.") from exc

    g2p = G2p()
    result: list[tuple[str, str]] = []
    for word in _WORDS.findall(text):
        phones = [str(phone) for phone in g2p(word.lower()) if str(phone).strip()]
        groups: list[list[str]] = []
        current: list[str] = []
        has_vowel = False
        for phone in phones:
            base = re.sub(r"[0-2]$", "", phone).upper()
            is_vowel = base in _VOWELS
            if is_vowel and has_vowel:
                groups.append(current)
                current = []
                has_vowel = False
            current.append(phone)
            if is_vowel:
                has_vowel = True
        if current:
            groups.append(current)
        if not groups:
            raise SoulXSVSError(f"Não foi possível gerar fonemas para a palavra: {word}")
        for index, group in enumerate(groups, start=1):
            label = word if len(groups) == 1 else f"{word}·{index}"
            token = "en_" + "-".join(group)
            result.append((label, token))
    if not result:
        raise SoulXSVSError("A tradução não contém palavras em inglês reconhecíveis.")
    return result


def _number_list(segment: dict[str, Any], field: str, cast):
    value = segment.get(field, "")
    if isinstance(value, str):
        parts = value.split()
    elif isinstance(value, list):
        parts = value
    else:
        raise SoulXSVSError(f"Metadado inválido: {field}.")
    try:
        return [cast(item) for item in parts]
    except (TypeError, ValueError) as exc:
        raise SoulXSVSError(f"Metadado inválido em {field}.") from exc


def build_translated_metadata(
    source_metadata: Sequence[dict[str, Any]],
    translated_segments: Sequence[str],
    target_language: str,
) -> list[dict[str, Any]]:
    """Create English SVS metadata with translated syllables mapped to source notes.

    The number and timing of source segments are retained. Within each segment,
    target syllables are distributed across the original duration and inherit
    the nearest source note pitch. This is an initial alignment, not a guarantee
    of perfect prosody; a human alignment review remains required.
    """
    target = target_language.strip().lower()
    if target not in SUPPORTED_TARGETS:
        raise SoulXSVSError(
            "O SoulX-Singer oficial ainda não oferece G2P/phoneme set para Português. "
            "A geração cantada neste pipeline está limitada a English por enquanto."
        )
    if not source_metadata or len(source_metadata) != len(translated_segments):
        raise SoulXSVSError(
            "É necessário fornecer exatamente uma tradução revisada para cada segmento musical detectado."
        )

    output: list[dict[str, Any]] = []
    for segment_index, (source, translated) in enumerate(zip(source_metadata, translated_segments)):
        if not isinstance(source, dict):
            raise SoulXSVSError(f"Segmento {segment_index + 1} inválido.")
        syllables = _english_syllables(str(translated or ""))
        durations = _number_list(source, "duration", float)
        pitches = _number_list(source, "note_pitch", int)
        note_types = _number_list(source, "note_type", int)
        source_tokens = str(source.get("text", "")).split()
        if (not durations or len(durations) != len(pitches)
                or len(pitches) != len(note_types) or len(note_types) != len(source_tokens)):
            raise SoulXSVSError(
                f"Segmento {segment_index + 1}: texto, duração, nota e tipo precisam ter o mesmo número de eventos."
            )
        if any(value <= 0 for value in durations):
            raise SoulXSVSError(f"Segmento {segment_index + 1}: duração musical inválida.")

        total_duration = sum(durations)
        voiced_duration = sum(
            duration for duration, token in zip(durations, source_tokens)
            if token not in {"<SP>", "<AP>"}
        )
        if voiced_duration <= 0:
            raise SoulXSVSError(f"Segmento {segment_index + 1}: não há eventos vocais para alinhar.")

        # Split the voiced timeline into target syllables and intersect those
        # intervals with original notes. This retains rests, note boundaries,
        # pitch contour and total segment duration.
        boundaries = [
            voiced_duration * index / len(syllables)
            for index in range(len(syllables) + 1)
        ]
        output_text: list[str] = []
        output_phonemes: list[str] = []
        output_durations: list[float] = []
        output_pitches: list[int] = []
        output_types: list[int] = []
        voiced_cursor = 0.0

        for duration, pitch, note_type, token in zip(
            durations, pitches, note_types, source_tokens
        ):
            if token in {"<SP>", "<AP>"}:
                output_text.append("<SP>")
                output_phonemes.append("<SP>")
                output_durations.append(duration)
                output_pitches.append(0)
                output_types.append(1)
                continue

            event_end = voiced_cursor + duration
            cursor = voiced_cursor
            while cursor < event_end - 1e-9:
                syllable_index = len(syllables) - 1
                for index in range(len(syllables)):
                    if boundaries[index] <= cursor + 1e-9 and boundaries[index + 1] > cursor + 1e-9:
                        syllable_index = index
                        break
                piece_end = min(event_end, boundaries[syllable_index + 1])
                if piece_end <= cursor + 1e-9:
                    piece_end = event_end
                label, phoneme = syllables[syllable_index]
                output_text.append(label)
                output_phonemes.append(phoneme)
                output_durations.append(piece_end - cursor)
                output_pitches.append(pitch)
                output_types.append(note_type)
                cursor = piece_end
            voiced_cursor = event_end

        if not output_durations:
            raise SoulXSVSError(f"Segmento {segment_index + 1}: alinhamento vazio.")
        rounded_durations = [round(value, 6) for value in output_durations]
        rounded_durations[-1] = round(total_duration - sum(rounded_durations[:-1]), 6)

        translated = dict(source)
        translated["language"] = "English"
        translated["text"] = " ".join(output_text)
        translated["phoneme"] = " ".join(output_phonemes)
        translated["duration"] = " ".join(f"{value:.6f}" for value in rounded_durations)
        translated["note_pitch"] = " ".join(str(value) for value in output_pitches)
        translated["note_type"] = " ".join(str(value) for value in output_types)
        # Score-conditioned SVS uses note_pitch. F0 is retained only as metadata
        # provenance and is not used by inference when --control score is set.
        output.append(translated)
    return output


def run_singing_translation(
    *,
    prompt_audio: Path,
    source_audio: Path,
    translated_segments: Sequence[str],
    workspace: Path,
    source_language: str = "Mandarin",
    target_language: str = "en",
    device: str = "cuda",
    timeout_seconds: int = 7200,
) -> Path:
    """Run preprocessing -> translated-note alignment -> official SVS -> mix."""
    if device != "cuda":
        raise SoulXSVSError("O pipeline SVS exige CUDA; processamento CPU não está habilitado.")
    target = target_language.strip().lower()
    if target not in SUPPORTED_TARGETS:
        raise SoulXSVSError(
            "Idioma de canto não suportado pelo inventário fonético oficial atual: Português ainda não disponível."
        )

    root = Path(os.environ.get("SOULX_ROOT", "/opt/SoulX-Singer")).resolve()
    prompt_audio = _required_file(Path(prompt_audio).resolve(), "Voz de referência")
    source_audio = _required_file(Path(source_audio).resolve(), "Música original")
    _required_file(root / "cli/inference.py", "Entrada oficial SoulX-Singer SVS")
    model = _required_file(root / "pretrained_models/SoulX-Singer/model.pt", "Modelo SoulX-Singer SVS")
    config = _required_file(root / "soulxsinger/config/soulxsinger.yaml", "Configuração SoulX")
    phoneset = _required_file(root / "soulxsinger/utils/phoneme/phone_set.json", "Inventário fonético SoulX")

    workspace = Path(workspace).resolve()
    prompt_dir = workspace / "prompt"
    source_dir = workspace / "source"
    output_dir = workspace / "output"
    for directory in (prompt_dir, source_dir, output_dir):
        directory.mkdir(parents=True, exist_ok=True)

    try:
        from preprocess.pipeline import PreprocessPipeline
    except ImportError as exc:
        raise SoulXSVSError("As dependências oficiais de pré-processamento SoulX não estão instaladas.") from exc

    prompt_pipeline = PreprocessPipeline(
        device=device, language="English", save_dir=str(prompt_dir),
        vocal_sep=False, max_merge_duration=30000, midi_transcribe=True,
    )
    prompt_pipeline.run(audio_path=str(prompt_audio), language="English")
    source_pipeline = PreprocessPipeline(
        device=device, language=source_language, save_dir=str(source_dir),
        vocal_sep=True, max_merge_duration=60000, midi_transcribe=True,
    )
    source_pipeline.run(audio_path=str(source_audio), language=source_language)

    prompt_vocal = _required_file(prompt_dir / "vocal.wav", "Vocal de referência processado")
    prompt_metadata_path = _required_file(prompt_dir / "metadata.json", "Metadados da voz de referência")
    source_vocal = _required_file(source_dir / "vocal.wav", "Vocal da música separado")
    accompaniment = _required_file(source_dir / "acc.wav", "Instrumental separado")
    source_metadata_path = _required_file(source_dir / "metadata.json", "Metadados musicais de origem")

    try:
        source_metadata = json.loads(source_metadata_path.read_text(encoding="utf-8"))
    except (OSError, json.JSONDecodeError) as exc:
        raise SoulXSVSError("Não foi possível ler os metadados musicais gerados pelo pré-processamento.") from exc
    translated_metadata = build_translated_metadata(
        source_metadata, translated_segments, target_language
    )
    target_metadata_path = workspace / "translated_metadata.json"
    target_metadata_path.write_text(
        json.dumps(translated_metadata, ensure_ascii=False, indent=2), encoding="utf-8"
    )

    _run(
        [
            os.sys.executable, "-m", "cli.inference",
            "--device", device,
            "--model_path", str(model),
            "--config", str(config),
            "--prompt_wav_path", str(prompt_vocal),
            "--prompt_metadata_path", str(prompt_metadata_path),
            "--target_metadata_path", str(target_metadata_path),
            "--phoneset_path", str(phoneset),
            "--save_dir", str(output_dir),
            "--auto_shift",
            "--pitch_shift", "0",
            "--control", "score",
            "--fp16",
        ],
        cwd=root,
        timeout=timeout_seconds,
    )
    generated_vocal = _required_file(output_dir / "generated.wav", "Vocal sintetizado em inglês")
    mixed = _mix_with_accompaniment(generated_vocal, accompaniment, output_dir / "translated_song.wav")
    return _required_file(mixed, "Música traduzida e mixada")
