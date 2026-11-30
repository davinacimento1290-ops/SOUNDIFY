import pytest
from fastapi import HTTPException

from app.main import (
    check_password,
    decode,
    enforce_provider_allowlist,
    hash_password,
    issue,
    provider,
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
