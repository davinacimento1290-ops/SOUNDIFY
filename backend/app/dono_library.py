import base64
import hashlib
import hmac
import json
import os
import re
import secrets
import sqlite3
import time
from pathlib import Path

from fastapi import APIRouter, Depends, File, Header, HTTPException, UploadFile
from fastapi.responses import FileResponse

router = APIRouter(prefix="/dono", tags=["DONO"])
MAX_FILE_BYTES = min(60 * 1024 * 1024, int(os.getenv("DONO_MAX_FILE_BYTES", os.getenv("MAX_UPLOAD_BYTES", "62914560"))))
MAX_LIBRARY_BYTES = max(MAX_FILE_BYTES, int(os.getenv("DONO_MAX_TOTAL_BYTES", str(450 * 1024 * 1024))))
ALLOWED = {
    ".mp3": {"audio/mpeg", "audio/mp3", "application/octet-stream"},
    ".mp4": {"video/mp4", "application/mp4", "application/octet-stream"},
}

def _db():
    path = Path(os.getenv("DATABASE_PATH", "/data/soundify.sqlite3"))
    path.parent.mkdir(parents=True, exist_ok=True)
    conn = sqlite3.connect(str(path), timeout=20)
    conn.row_factory = sqlite3.Row
    conn.execute("PRAGMA foreign_keys=ON")
    conn.execute("PRAGMA journal_mode=WAL")
    return conn

@router.on_event("startup")
def _startup():
    conn = _db()
    try:
        conn.executescript("""
        CREATE TABLE IF NOT EXISTS dono_admins(
            id TEXT PRIMARY KEY,
            email TEXT NOT NULL UNIQUE COLLATE NOCASE,
            password_hash TEXT NOT NULL,
            created_at INTEGER NOT NULL
        );
        CREATE TABLE IF NOT EXISTS dono_files(
            id TEXT PRIMARY KEY,
            owner_id TEXT NOT NULL REFERENCES dono_admins(id),
            display_name TEXT NOT NULL,
            original_name TEXT NOT NULL,
            extension TEXT NOT NULL,
            mime_type TEXT NOT NULL,
            byte_size INTEGER NOT NULL CHECK(byte_size > 0),
            sha256 TEXT NOT NULL,
            storage_name TEXT NOT NULL UNIQUE,
            created_at INTEGER NOT NULL,
            updated_at INTEGER NOT NULL
        );
        CREATE INDEX IF NOT EXISTS dono_files_created_idx ON dono_files(created_at DESC);
        """)
        conn.commit()
        # Optional one-time owner provisioning from a Railway secret.
        # The email is internal only; the mobile DONO login remains password-only.
        bootstrap_password = os.getenv("DONO_OWNER_PASSWORD", "")
        if bootstrap_password:
            if not 12 <= len(bootstrap_password) <= 128:
                raise RuntimeError("DONO_OWNER_PASSWORD must contain 12 to 128 characters")
            conn.execute("BEGIN IMMEDIATE")
            existing_owner = conn.execute("SELECT 1 FROM dono_admins LIMIT 1").fetchone()
            if existing_owner is None:
                owner_id = secrets.token_urlsafe(18)
                conn.execute(
                    "INSERT INTO dono_admins(id,email,password_hash,created_at) VALUES(?,?,?,?)",
                    (owner_id, "owner@soundify.invalid", _hash_password(bootstrap_password), int(time.time())),
                )
            conn.commit()
    finally:
        conn.close()

def _b64e(value: bytes) -> str:
    return base64.urlsafe_b64encode(value).rstrip(b"=").decode()

def _b64d(value: str) -> bytes:
    return base64.urlsafe_b64decode(value + "=" * (-len(value) % 4))

def _secret() -> bytes:
    value = os.getenv("JWT_SECRET", "")
    if len(value) < 32:
        raise HTTPException(503, "Autenticação do DONO indisponível: JWT_SECRET não configurado.")
    return value.encode()

def _issue(subject: str) -> str:
    now = int(time.time())
    head = _b64e(b'{"alg":"HS256","typ":"JWT"}')
    body = _b64e(json.dumps({"sub": subject, "iat": now, "exp": now + 43200}, separators=(",", ":")).encode())
    unsigned = head + "." + body
    signature = _b64e(hmac.new(_secret(), unsigned.encode(), hashlib.sha256).digest())
    return unsigned + "." + signature

def _subject(token: str) -> str:
    try:
        head, body, signature = token.split(".")
        if json.loads(_b64d(head)).get("alg") != "HS256":
            raise ValueError("algorithm")
        expected = _b64e(hmac.new(_secret(), (head + "." + body).encode(), hashlib.sha256).digest())
        if not hmac.compare_digest(signature, expected):
            raise ValueError("signature")
        claims = json.loads(_b64d(body))
        now = int(time.time())
        issued, expires = int(claims["iat"]), int(claims["exp"])
        subject = str(claims["sub"])
        if not subject or issued > now + 60 or expires <= now or expires - issued > 43200:
            raise ValueError("claims")
        return subject
    except HTTPException:
        raise
    except Exception as exc:
        raise HTTPException(401, "Sessão inválida ou expirada.") from exc

def _hash_password(password: str) -> str:
    salt = secrets.token_bytes(16)
    digest = hashlib.scrypt(password.encode(), salt=salt, n=16384, r=8, p=1, dklen=32)
    return "scrypt$" + _b64e(salt) + "$" + _b64e(digest)

def _verify_password(password: str, stored: str) -> bool:
    try:
        scheme, salt, expected = stored.split("$", 2)
        actual = hashlib.scrypt(password.encode(), salt=_b64d(salt), n=16384, r=8, p=1, dklen=32)
        return scheme == "scrypt" and hmac.compare_digest(_b64e(actual), expected)
    except Exception:
        return False

def _bearer(authorization: str | None = Header(default=None)) -> str:
    if not authorization or not authorization.lower().startswith("bearer "):
        raise HTTPException(401, "Autenticação obrigatória.")
    return authorization.split(" ", 1)[1].strip()

def _user(token: str = Depends(_bearer)):
    subject = _subject(token)
    if subject.startswith("dono:"):
        raise HTTPException(403, "Use uma sessão de usuário Soundify.")
    conn = _db()
    try:
        row = conn.execute("SELECT id,email FROM users WHERE id=?", (subject,)).fetchone()
    finally:
        conn.close()
    if row is None:
        raise HTTPException(401, "Conta Soundify não encontrada.")
    return {"id": row["id"], "email": row["email"]}

def _owner(token: str = Depends(_bearer)):
    subject = _subject(token)
    if not subject.startswith("dono:"):
        raise HTTPException(403, "Apenas o proprietário do DONO pode executar esta ação.")
    owner_id = subject[5:]
    conn = _db()
    try:
        row = conn.execute("SELECT id,email FROM dono_admins WHERE id=?", (owner_id,)).fetchone()
    finally:
        conn.close()
    if row is None:
        raise HTTPException(401, "Sessão do proprietário revogada.")
    return {"id": row["id"], "email": row["email"]}

def _file_row(file_id: str):
    conn = _db()
    try:
        row = conn.execute("SELECT * FROM dono_files WHERE id=?", (file_id,)).fetchone()
    finally:
        conn.close()
    if row is None:
        raise HTTPException(404, "Arquivo não encontrado.")
    return row

def _storage_dir() -> Path:
    path = Path(os.getenv("DONO_STORAGE_DIR", "/data/dono")).resolve()
    path.mkdir(parents=True, exist_ok=True)
    return path

def _valid_signature(path: Path, extension: str) -> bool:
    with path.open("rb") as stream:
        header = stream.read(16)
    if extension == ".mp4":
        return len(header) >= 12 and header[4:8] == b"ftyp"
    if extension == ".mp3":
        return header.startswith(b"ID3") or (len(header) >= 2 and header[0] == 0xFF and (header[1] & 0xE0) == 0xE0)
    return False

def _public(row):
    return {
        "id": row["id"],
        "name": row["display_name"],
        "filename": row["original_name"],
        "type": row["extension"][1:],
        "mime_type": row["mime_type"],
        "size_bytes": row["byte_size"],
        "sha256": row["sha256"],
        "created_at": row["created_at"],
        "stream_url": f"/dono/files/{row['id']}/stream",
    }

@router.post("/setup", status_code=201)
def setup_owner(data: dict, x_dono_setup_token: str | None = Header(default=None)):
    expected = os.getenv("DONO_SETUP_TOKEN", "")
    if len(expected) < 32 or not x_dono_setup_token or not hmac.compare_digest(x_dono_setup_token, expected):
        raise HTTPException(403, "Token de configuração inválido.")
    email = str(data.get("email", "")).strip().lower()
    password = str(data.get("password", ""))
    if not re.fullmatch(r"[^\s@]{1,64}@[^\s@]{1,190}\.[^\s@]{2,}", email):
        raise HTTPException(422, "E-mail inválido.")
    if not 12 <= len(password) <= 128:
        raise HTTPException(422, "A senha do proprietário deve ter de 12 a 128 caracteres.")
    conn = _db()
    try:
        conn.execute("BEGIN IMMEDIATE")
        if conn.execute("SELECT 1 FROM dono_admins LIMIT 1").fetchone():
            raise HTTPException(409, "O proprietário já foi configurado. O setup é de uso único.")
        owner_id = secrets.token_urlsafe(18)
        conn.execute("INSERT INTO dono_admins(id,email,password_hash,created_at) VALUES(?,?,?,?)",
                     (owner_id, email, _hash_password(password), int(time.time())))
        conn.commit()
    except Exception:
        conn.rollback()
        raise
    finally:
        conn.close()
    return {"access_token": _issue("dono:" + owner_id), "token_type": "bearer", "expires_in": 43200}

@router.post("/auth/login")
def owner_login(data: dict):
    # Existe apenas um proprietário DONO. O e-mail permanece como dado interno
    # de provisionamento, mas não é solicitado na tela de acesso do aplicativo.
    password = str(data.get("password", ""))
    conn = _db()
    try:
        rows = conn.execute("SELECT id,password_hash FROM dono_admins LIMIT 2").fetchall()
    finally:
        conn.close()
    if len(rows) != 1 or not _verify_password(password, rows[0]["password_hash"]):
        raise HTTPException(401, "Senha DONO incorreta ou administrador não configurado.")
    return {"access_token": _issue("dono:" + rows[0]["id"]), "token_type": "bearer", "expires_in": 43200}

@router.get("/auth/me")
def owner_me(owner=Depends(_owner)):
    return {"id": owner["id"], "email": owner["email"], "role": "owner"}

@router.get("/files")
def catalog(user=Depends(_user)):
    conn = _db()
    try:
        rows = conn.execute("SELECT * FROM dono_files ORDER BY created_at DESC, id DESC").fetchall()
    finally:
        conn.close()
    return {"items": [_public(row) for row in rows], "count": len(rows)}

@router.get("/admin/files")
def admin_catalog(owner=Depends(_owner)):
    conn = _db()
    try:
        rows = conn.execute("SELECT * FROM dono_files ORDER BY created_at DESC, id DESC").fetchall()
    finally:
        conn.close()
    return {"items": [_public(row) for row in rows], "count": len(rows)}

@router.post("/files", status_code=201)
async def upload_file(file: UploadFile = File(...), name: str | None = None, owner=Depends(_owner)):
    original = Path(file.filename or "").name
    extension = Path(original).suffix.lower()
    mime = (file.content_type or "application/octet-stream").lower()
    if extension not in ALLOWED or mime not in ALLOWED[extension]:
        await file.close()
        raise HTTPException(415, "O DONO aceita somente arquivos MP3 e MP4 válidos.")
    display_name = (name or Path(original).stem).strip()
    if not display_name or len(display_name) > 120:
        await file.close()
        raise HTTPException(422, "O nome deve ter de 1 a 120 caracteres.")
    storage = _storage_dir()
    storage_name = secrets.token_hex(24) + extension
    temporary = storage / (storage_name + ".upload")
    destination = storage / storage_name
    digest = hashlib.sha256()
    size = 0
    try:
        with temporary.open("xb") as output:
            while True:
                chunk = await file.read(1024 * 1024)
                if not chunk:
                    break
                size += len(chunk)
                if size > MAX_FILE_BYTES:
                    raise HTTPException(413, "Arquivo excede o limite individual permitido.")
                digest.update(chunk)
                output.write(chunk)
        if size == 0 or not _valid_signature(temporary, extension):
            raise HTTPException(415, "O conteúdo do arquivo não corresponde a um MP3 ou MP4 válido.")
        conn = _db()
        try:
            conn.execute("BEGIN IMMEDIATE")
            used = conn.execute("SELECT COALESCE(SUM(byte_size),0) AS total FROM dono_files").fetchone()["total"]
            if used + size > MAX_LIBRARY_BYTES:
                raise HTTPException(507, "O espaço reservado à biblioteca DONO está cheio.")
            os.replace(temporary, destination)
            file_id = secrets.token_urlsafe(18)
            now = int(time.time())
            conn.execute("""INSERT INTO dono_files
                (id,owner_id,display_name,original_name,extension,mime_type,byte_size,sha256,storage_name,created_at,updated_at)
                VALUES(?,?,?,?,?,?,?,?,?,?,?)""",
                (file_id, owner["id"], display_name, original[:240], extension, mime, size, digest.hexdigest(), storage_name, now, now))
            conn.commit()
        except Exception:
            conn.rollback()
            destination.unlink(missing_ok=True)
            raise
        finally:
            conn.close()
        row = _file_row(file_id)
        return _public(row)
    finally:
        temporary.unlink(missing_ok=True)
        await file.close()

@router.patch("/files/{file_id}")
def rename_file(file_id: str, data: dict, owner=Depends(_owner)):
    name = str(data.get("name", "")).strip()
    if not name or len(name) > 120:
        raise HTTPException(422, "O nome deve ter de 1 a 120 caracteres.")
    conn = _db()
    try:
        cur = conn.execute("UPDATE dono_files SET display_name=?,updated_at=? WHERE id=?",
                           (name, int(time.time()), file_id))
        if cur.rowcount == 0:
            raise HTTPException(404, "Arquivo não encontrado.")
        conn.commit()
        row = conn.execute("SELECT * FROM dono_files WHERE id=?", (file_id,)).fetchone()
    finally:
        conn.close()
    return _public(row)

@router.delete("/files/{file_id}")
def delete_file(file_id: str, owner=Depends(_owner)):
    conn = _db()
    try:
        conn.execute("BEGIN IMMEDIATE")
        row = conn.execute("SELECT storage_name FROM dono_files WHERE id=?", (file_id,)).fetchone()
        if row is None:
            raise HTTPException(404, "Arquivo não encontrado.")
        conn.execute("DELETE FROM dono_files WHERE id=?", (file_id,))
        conn.commit()
    except Exception:
        conn.rollback()
        raise
    finally:
        conn.close()
    (_storage_dir() / row["storage_name"]).unlink(missing_ok=True)
    return {"deleted": True, "id": file_id}

@router.get("/files/{file_id}/stream")
def stream_file(file_id: str, user=Depends(_user)):
    row = _file_row(file_id)
    path = (_storage_dir() / row["storage_name"]).resolve()
    if path.parent != _storage_dir() or not path.is_file():
        raise HTTPException(410, "O arquivo não está mais disponível.")
    return FileResponse(str(path), media_type=row["mime_type"], filename=row["original_name"],
                        headers={"Cache-Control": "private, no-store", "X-Content-Type-Options": "nosniff"})
