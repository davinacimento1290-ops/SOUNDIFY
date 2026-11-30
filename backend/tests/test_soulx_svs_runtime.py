import pytest

from app import soulx_svs_runtime


def _source_segment():
    return {
        "index": "vocal_0",
        "language": "Mandarin",
        "time": [1200, 3200],
        "duration": "0.5 0.5 0.5 0.5",
        "text": "原 歌 词 词",
        "phoneme": "zh_yuan2 zh_ge1 zh_ci2",
        "note_pitch": "60 62 64 65",
        "note_type": "2 2 2 2",
        "f0": "120 121 122",
    }


def test_build_translated_metadata_preserves_timeline_and_maps_source_pitch(monkeypatch):
    monkeypatch.setattr(
        soulx_svs_runtime,
        "_english_syllables",
        lambda text: [("hello·1", "en_HH-AH0"), ("hello·2", "en_L-OW1"), ("world", "en_W-ER1-L-D")],
    )

    result = soulx_svs_runtime.build_translated_metadata(
        [_source_segment()], ["hello world"], "en"
    )

    assert len(result) == 1
    segment = result[0]
    assert segment["language"] == "English"
    assert segment["time"] == [1200, 3200]
    assert segment["text"] == "hello·1 hello·1 hello·2 hello·2 world world"
    assert segment["phoneme"] == "en_HH-AH0 en_HH-AH0 en_L-OW1 en_L-OW1 en_W-ER1-L-D en_W-ER1-L-D"
    assert len(segment["duration"].split()) == 6
    assert len(segment["note_pitch"].split()) == 6
    assert len(segment["note_type"].split()) == 6
    assert sum(map(float, segment["duration"].split())) == pytest.approx(2.0)
    assert segment["note_pitch"].split() == ["60", "62", "62", "64", "64", "65"]


def test_build_translated_metadata_rejects_portuguese_until_g2p_exists():
    with pytest.raises(soulx_svs_runtime.SoulXSVSError, match="Português"):
        soulx_svs_runtime.build_translated_metadata(
            [_source_segment()], ["letra traduzida"], "pt"
        )


def test_build_translated_metadata_requires_one_reviewed_translation_per_segment(monkeypatch):
    monkeypatch.setattr(
        soulx_svs_runtime,
        "_english_syllables",
        lambda text: [("hello", "en_HH-AH0-L-OW1")],
    )
    with pytest.raises(soulx_svs_runtime.SoulXSVSError, match="exatamente uma tradução"):
        soulx_svs_runtime.build_translated_metadata(
            [_source_segment(), _source_segment()], ["hello"], "en"
        )


def test_build_translated_metadata_rejects_mismatched_note_arrays(monkeypatch):
    monkeypatch.setattr(
        soulx_svs_runtime,
        "_english_syllables",
        lambda text: [("hello", "en_HH-AH0-L-OW1")],
    )
    source = _source_segment()
    source["note_pitch"] = "60 62"
    with pytest.raises(soulx_svs_runtime.SoulXSVSError, match="mesmo número"):
        soulx_svs_runtime.build_translated_metadata([source], ["hello"], "en")


def test_build_translated_metadata_preserves_source_rests(monkeypatch):
    monkeypatch.setattr(
        soulx_svs_runtime,
        "_english_syllables",
        lambda text: [("hello", "en_HH-AH0-L-OW1")],
    )
    source = {
        "time": [0, 2000],
        "text": "a <SP> b",
        "duration": "0.5 0.25 1.25",
        "note_pitch": "60 0 64",
        "note_type": "2 1 2",
        "phoneme": "en_AH0 <SP> en_B",
        "f0": "",
    }

    result = soulx_svs_runtime.build_translated_metadata(
        [source], ["hello"], "en"
    )[0]

    assert result["text"] == "hello <SP> hello"
    assert result["note_pitch"] == "60 0 64"
    assert result["note_type"] == "2 1 2"
    assert list(map(float, result["duration"].split())) == pytest.approx([0.5, 0.25, 1.25])
