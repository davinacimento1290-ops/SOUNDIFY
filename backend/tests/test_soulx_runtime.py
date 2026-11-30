from pathlib import Path

import pytest

from app import soulx_runtime


def _prepare_runtime(root: Path) -> None:
    required = [
        "cli/inference_svc.py",
        "pretrained_models/SoulX-Singer/model-svc.pt",
        "soulxsinger/config/soulxsinger.yaml",
        "pretrained_models/SoulX-Singer-Preprocess/rmvpe/rmvpe.pt",
    ]
    for relative in required:
        target = root / relative
        target.parent.mkdir(parents=True, exist_ok=True)
        target.write_bytes(b"test-fixture")


def test_runtime_runs_reference_preprocess_source_preprocess_and_svc(tmp_path, monkeypatch):
    root = tmp_path / "SoulX-Singer"
    _prepare_runtime(root)
    reference = tmp_path / "reference.wav"
    source = tmp_path / "source.wav"
    reference.write_bytes(b"reference")
    source.write_bytes(b"source")
    calls = []

    def fake_run(command, *, cwd, timeout):
        calls.append((list(command), Path(cwd), timeout))
        if "-m" in command and "preprocess.pipeline" in command:
            save_dir = Path(command[command.index("--save_dir") + 1])
            save_dir.mkdir(parents=True, exist_ok=True)
            (save_dir / "vocal.wav").write_bytes(b"vocal")
            (save_dir / "vocal_f0.npy").write_bytes(b"f0")
            if command[command.index("--vocal_sep") + 1] == "True":
                (save_dir / "acc.wav").write_bytes(b"accompaniment")
        elif "cli.inference_svc" in command:
            output_dir = Path(command[command.index("--save_dir") + 1])
            output_dir.mkdir(parents=True, exist_ok=True)
            (output_dir / "generated.wav").write_bytes(b"generated")

    monkeypatch.setenv("SOULX_ROOT", str(root))
    monkeypatch.setattr(soulx_runtime, "_run", fake_run)

    def fake_mix(vocal, accompaniment, output):
        output.parent.mkdir(parents=True, exist_ok=True)
        output.write_bytes(b"mixed-audio")
        return output

    monkeypatch.setattr(soulx_runtime, "_mix_with_accompaniment", fake_mix)

    result = soulx_runtime.run_voice_conversion(
        reference_audio=reference,
        source_audio=source,
        workspace=tmp_path / "job",
    )

    assert result.name == "generated_mix.wav"
    assert result.read_bytes() == b"mixed-audio"
    assert len(calls) == 3
    assert calls[0][0][calls[0][0].index("--vocal_sep") + 1] == "False"
    assert calls[1][0][calls[1][0].index("--vocal_sep") + 1] == "True"
    assert "cli.inference_svc" in calls[2][0]
    assert all(call[1] == root for call in calls)


def test_runtime_fails_closed_when_cuda_is_not_selected(tmp_path, monkeypatch):
    root = tmp_path / "SoulX-Singer"
    _prepare_runtime(root)
    monkeypatch.setenv("SOULX_ROOT", str(root))

    with pytest.raises(soulx_runtime.SoulXRuntimeError, match="CUDA"):
        soulx_runtime.run_voice_conversion(
            reference_audio=tmp_path / "reference.wav",
            source_audio=tmp_path / "source.wav",
            workspace=tmp_path / "job",
            device="cpu",
        )


def test_runtime_rejects_missing_model_before_launching_process(tmp_path, monkeypatch):
    root = tmp_path / "SoulX-Singer"
    (root / "cli").mkdir(parents=True)
    (root / "cli/inference_svc.py").write_text("# official entry point")
    monkeypatch.setenv("SOULX_ROOT", str(root))
    called = []
    monkeypatch.setattr(soulx_runtime, "_run", lambda *args, **kwargs: called.append(args))

    reference = tmp_path / "reference.wav"
    source = tmp_path / "source.wav"
    reference.write_bytes(b"reference")
    source.write_bytes(b"source")

    with pytest.raises(soulx_runtime.SoulXRuntimeError, match="Modelo SoulX-Singer-SVC"):
        soulx_runtime.run_voice_conversion(
            reference_audio=reference,
            source_audio=source,
            workspace=tmp_path / "job",
        )
    assert called == []
