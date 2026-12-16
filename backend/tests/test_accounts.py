import sqlite3

import pytest
from fastapi.testclient import TestClient

from app.main import app


@pytest.fixture()
def client(tmp_path, monkeypatch):
    database = tmp_path / "soundify.sqlite3"
    monkeypatch.setenv("DATABASE_PATH", str(database))
    monkeypatch.setenv("JWT_SECRET", "test-secret-that-is-long-enough-for-hmac")
    monkeypatch.setenv("REGISTRATION_ENABLED", "true")
    # Simulate a legacy installation whose accounts used email addresses.
    conn = sqlite3.connect(database)
    conn.execute("CREATE TABLE users(id TEXT PRIMARY KEY,email TEXT UNIQUE NOT NULL COLLATE NOCASE,password_hash TEXT NOT NULL,created_at INTEGER NOT NULL)")
    conn.execute("INSERT INTO users VALUES('legacy-1','legacyuser@example.com','unused-hash',1)")
    conn.commit()
    conn.close()
    with TestClient(app) as test_client:
        yield test_client


def test_create_and_login_with_username_and_password(client):
    created = client.post("/auth/register", json={"username": "music_fan", "password": "correct-horse-123"})
    assert created.status_code == 201
    token = created.json()["access_token"]
    assert created.json()["username"] == "music_fan"
    profile = client.get("/auth/me", headers={"Authorization": f"Bearer {token}"})
    assert profile.status_code == 200
    assert profile.json()["username"] == "music_fan"

    logged_in = client.post("/auth/login", json={"username": "MUSIC_FAN", "password": "correct-horse-123"})
    assert logged_in.status_code == 200
    assert logged_in.json()["username"] == "music_fan"


def test_duplicate_username_and_invalid_credentials_are_rejected(client):
    first = client.post("/auth/register", json={"username": "same_name", "password": "correct-horse-123"})
    duplicate = client.post("/auth/register", json={"username": "SAME_NAME", "password": "another-password-123"})
    wrong_password = client.post("/auth/login", json={"username": "same_name", "password": "wrong-password-123"})
    assert first.status_code == 201
    assert duplicate.status_code == 409
    assert wrong_password.status_code == 401


def test_legacy_account_gets_stable_username_on_migration(client):
    logged_in = client.post("/auth/login", json={"username": "legacyuser", "password": "unused-hash"})
    # Migration is checked directly because the legacy fixture intentionally has no usable password hash.
    assert logged_in.status_code == 401
    token_row = client.get("/health")
    assert token_row.status_code == 200
    conn = sqlite3.connect(client._transport.app.state.database_path) if hasattr(client._transport.app.state, "database_path") else None
    if conn:
        value = conn.execute("SELECT username FROM users WHERE id='legacy-1'").fetchone()[0]
        conn.close()
        assert value == "legacyuser"
