import os
import sqlite3

import pytest
from fastapi import FastAPI
from fastapi.testclient import TestClient

from app.dono_library import router, _issue


@pytest.fixture()
def client(tmp_path, monkeypatch):
    db_path = tmp_path / "soundify.sqlite3"
    monkeypatch.setenv("DATABASE_PATH", str(db_path))
    monkeypatch.setenv("JWT_SECRET", "test-secret-that-is-long-enough-for-hmac")
    monkeypatch.setenv("DONO_SETUP_TOKEN", "setup-token-for-tests-longer-than-32-chars")
    monkeypatch.setenv("DONO_STORAGE_DIR", str(tmp_path / "dono"))
    monkeypatch.setenv("DONO_MAX_TOTAL_BYTES", str(2 * 1024 * 1024))
    conn = sqlite3.connect(db_path)
    conn.execute("CREATE TABLE users(id TEXT PRIMARY KEY,email TEXT UNIQUE NOT NULL,password_hash TEXT NOT NULL,created_at INTEGER NOT NULL)")
    conn.execute("INSERT INTO users VALUES('user-1','listener@example.com','unused',1)")
    conn.commit()
    conn.close()

    app = FastAPI()
    app.include_router(router)
    with TestClient(app) as test_client:
        yield test_client


def create_owner(client):
    response = client.post(
        "/dono/setup",
        headers={"X-DONO-Setup-Token": os.environ["DONO_SETUP_TOKEN"]},
        json={"email": "owner@example.com", "password": "A-long-test-password-123"},
    )
    assert response.status_code == 201
    return response.json()["access_token"]


def test_owner_setup_is_one_time_and_owner_login_works(client):
    token = create_owner(client)
    assert client.get("/dono/auth/me", headers={"Authorization": f"Bearer {token}"}).json()["role"] == "owner"
    second = client.post(
        "/dono/setup",
        headers={"X-DONO-Setup-Token": os.environ["DONO_SETUP_TOKEN"]},
        json={"email": "other@example.com", "password": "Another-long-password-123"},
    )
    assert second.status_code == 409
    login = client.post("/dono/auth/login", json={"password": "A-long-test-password-123"})
    assert login.status_code == 200


def test_only_owner_can_upload_edit_and_delete_and_users_can_play(client):
    owner = create_owner(client)
    owner_headers = {"Authorization": f"Bearer {owner}"}
    audio = b"\xff\xfb\x90\x64" + (b"\x00" * 2048)
    user_headers = {"Authorization": "Bearer " + _issue("user-1")}
    denied = client.post("/dono/files", headers=user_headers, files={"file": ("track.mp3", audio, "audio/mpeg")})
    assert denied.status_code == 403
    uploaded = client.post("/dono/files", headers=owner_headers, files={"file": ("track.mp3", audio, "audio/mpeg")})
    assert uploaded.status_code == 201
    file_id = uploaded.json()["id"]
    assert client.get("/dono/files", headers=user_headers).json()["count"] == 1
    streamed = client.get(f"/dono/files/{file_id}/stream", headers=user_headers)
    assert streamed.status_code == 200
    assert streamed.content == audio
    # The owner can also browse and play the same shared catalog from the floating player.
    assert client.get("/dono/files", headers=owner_headers).json()["count"] == 1
    owner_stream = client.get(f"/dono/files/{file_id}/stream", headers=owner_headers)
    assert owner_stream.status_code == 200 and owner_stream.content == audio
    renamed = client.patch(f"/dono/files/{file_id}", headers=owner_headers, json={"name": "Minha faixa"})
    assert renamed.status_code == 200 and renamed.json()["name"] == "Minha faixa"
    deleted = client.delete(f"/dono/files/{file_id}", headers=owner_headers)
    assert deleted.status_code == 200
    assert client.get("/dono/files", headers=user_headers).json()["count"] == 0


def test_rejects_wrong_media_signature(client):
    owner = create_owner(client)
    response = client.post(
        "/dono/files",
        headers={"Authorization": f"Bearer {owner}"},
        files={"file": ("fake.mp4", b"not an mp4", "video/mp4")},
    )
    assert response.status_code == 415
