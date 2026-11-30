import base64
import pytest
from fastapi import HTTPException

from app.main import (
    check_password,
    decode,
    enforce_provider_allowlist,
    hash_password,
    issue,
    provider,
    find_output_file_id,
)


def test_password_hash_is_salted_and_verifiable():
    first = hash_password("a-long-example-password")
    second = hash_password("a-long-example-password")
    assert first != second
    assert check_password("a-long-example-password", first)
    assert not check_password("wrong-password", first)


def test_signed_token_round_trip(monkeypatch):
    monkeypatch.setenv("JWT_SECRET", "test-secret-material-at-least-32-bytes-long")
    token = issue("test-user-id")
    assert decode(token) == "test-user-id"


def test_provider_is_disabled_by_default(monkeypatch):
    monkeypatch.delenv("SOUNDVERSE_API_KEY", raising=False)
    monkeypatch.setenv("SOUNDVERSE_ENABLED", "false")
    with pytest.raises(HTTPException) as error:
        provider()
    assert error.value.status_code == 503


def test_provider_allowlist_fails_closed(monkeypatch):
    monkeypatch.delenv("SOUNDVERSE_ALLOWED_EMAILS", raising=False)
    with pytest.raises(HTTPException) as error:
        enforce_provider_allowlist({"email": "user@example.com"})
    assert error.value.status_code == 403


def test_token_rejects_non_hs256_header(monkeypatch):
    monkeypatch.setenv("JWT_SECRET", "test-secret-material-at-least-32-bytes-long")
    token = issue("test-user-id")
    _, payload, signature = token.split(".")
    bad_header = base64.urlsafe_b64encode(b'{"alg":"none","typ":"JWT"}').rstrip(b"=").decode()
    with pytest.raises(HTTPException) as error:
        decode(bad_header + "." + payload + "." + signature)
    assert error.value.status_code == 401


def test_output_file_lookup_does_not_return_uploaded_input_file():
    response = {
        "input": {"song_file_id": "uploaded-source-id"},
        "output": {"assets": [{"file_id": "generated-audio-id"}]},
    }
    assert find_output_file_id(response) == "generated-audio-id"


def test_output_file_lookup_returns_none_when_only_input_exists():
    response = {"input": {"song_file_id": "uploaded-source-id"}}
    assert find_output_file_id(response) is None
