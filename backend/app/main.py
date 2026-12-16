import base64
import hashlib
import hmac
import json
import os
import re
import secrets
import sqlite3
import threading
import time
from pathlib import Path

from fastapi import Depends, FastAPI, HTTPException
from fastapi.security import HTTPAuthorizationCredentials, HTTPBearer

from app.dono_library import router as dono_router

app = FastAPI(
    title="SOUNDIFY API",
    version="1.0.0",
    docs_url=None,
    redoc_url=None,
    openapi_url=None,
)
auth = HTTPBearer(auto_error=False)
_rate_buckets = {}
_rate_lock = threading.Lock()


def db():
    path = Path(os.getenv("DATABASE_PATH", "/data/soundify.sqlite3"))
    path.parent.mkdir(parents=True, exist_ok=True)
    conn = sqlite3.connect(str(path), timeout=20)
    conn.row_factory = sqlite3.Row
    conn.execute("PRAGMA foreign_keys=ON")
    conn.execute("PRAGMA journal_mode=WAL")
    return conn


@app.on_event("startup")
def startup():
    conn = db()
    try:
        conn.execute(
            """CREATE TABLE IF NOT EXISTS users(
                id TEXT PRIMARY KEY,
                email TEXT UNIQUE NOT NULL COLLATE NOCASE,
                password_hash TEXT NOT NULL,
                created_at INTEGER NOT NULL
            )"""
        )
        columns = {row["name"] for row in conn.execute("PRAGMA table_info(users)").fetchall()}
        if "username" not in columns:
            conn.execute("ALTER TABLE users ADD COLUMN username TEXT")
        rows = conn.execute(
            "SELECT id,email FROM users WHERE username IS NULL OR username=''"
        ).fetchall()
        for row in rows:
            base = re.sub(r"[^a-z0-9_]", "", row["email"].split("@", 1)[0].lower())[:20] or "usuario"
            candidate = base
            suffix = hashlib.sha256(row["id"].encode()).hexdigest()[:6]
            while conn.execute(
                "SELECT 1 FROM users WHERE username=? COLLATE NOCASE AND id<>?",
                (candidate, row["id"]),
            ).fetchone():
                candidate = (base[:13] + "_" + suffix)[:20]
                suffix = hashlib.sha256((suffix + row["id"]).encode()).hexdigest()[:6]
            conn.execute("UPDATE users SET username=? WHERE id=?", (candidate, row["id"]))
        conn.execute(
            "CREATE UNIQUE INDEX IF NOT EXISTS users_username_unique ON users(username COLLATE NOCASE)"
        )
        conn.commit()
    finally:
        conn.close()


@app.middleware("http")
async def security_headers(request, call_next):
    response = await call_next(request)
    response.headers.update({
        "X-Content-Type-Options": "nosniff",
        "X-Frame-Options": "DENY",
        "Cache-Control": "no-store",
        "Referrer-Policy": "no-referrer",
    })
    return response


def _b64e(value: bytes) -> str:
    return base64.urlsafe_b64encode(value).rstrip(b"=").decode()


def _b64d(value: str) -> bytes:
    return base64.urlsafe_b64decode(value + "=" * (-len(value) % 4))


def _secret() -> bytes:
    value = os.getenv("JWT_SECRET", "")
    if len(value) < 32:
        raise HTTPException(503, "Autenticação ainda não está configurada pelo administrador.")
    return value.encode()


def _issue(subject: str) -> str:
    now = int(time.time())
    header = _b64e(b'{"alg":"HS256","typ":"JWT"}')
    payload = _b64e(json.dumps(
        {"sub": subject, "iat": now, "exp": now + 43200},
        separators=(",", ":"),
    ).encode())
    unsigned = header + "." + payload
    signature = _b64e(hmac.new(_secret(), unsigned.encode(), hashlib.sha256).digest())
    return unsigned + "." + signature


def _subject(token: str) -> str:
    try:
        header, payload, signature = token.split(".")
        if json.loads(_b64d(header)).get("alg") != "HS256":
            raise ValueError("algorithm")
        unsigned = header + "." + payload
        expected = _b64e(hmac.new(_secret(), unsigned.encode(), hashlib.sha256).digest())
        if not hmac.compare_digest(signature, expected):
            raise ValueError("signature")
        claims = json.loads(_b64d(payload))
        now = int(time.time())
        issued = int(claims["iat"])
        expires = int(claims["exp"])
        subject = str(claims["sub"]).strip()
        if not subject or issued > now + 60 or expires <= now or expires - issued > 43200:
            raise ValueError("claims")
        return subject
    except HTTPException:
        raise
    except Exception as error:
        raise HTTPException(401, "Sessão inválida ou expirada.") from error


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


def _rate_limit(key: str, limit: int, window_seconds: int):
    now = time.time()
    with _rate_lock:
        bucket = [stamp for stamp in _rate_buckets.get(key, []) if now - stamp < window_seconds]
        if len(bucket) >= limit:
            raise HTTPException(429, "Muitas tentativas. Aguarde e tente novamente.")
        bucket.append(now)
        _rate_buckets[key] = bucket


def _current_user(credentials: HTTPAuthorizationCredentials = Depends(auth)):
    if credentials is None or credentials.scheme.lower() != "bearer":
        raise HTTPException(401, "Autenticação obrigatória.")
    subject = _subject(credentials.credentials)
    if subject.startswith("dono:"):
        raise HTTPException(403, "Use uma sessão de conta Soundify.")
    conn = db()
    try:
        row = conn.execute(
            "SELECT id,email,username FROM users WHERE id=?", (subject,)
        ).fetchone()
    finally:
        conn.close()
    if row is None:
        raise HTTPException(401, "Conta Soundify não encontrada.")
    return {"id": row["id"], "email": row["email"], "username": row["username"]}


@app.get("/health")
def health():
    return {"status": "ok", "service": "soundify-api"}


@app.post("/auth/register", status_code=201)
def register(data: dict):
    if os.getenv("REGISTRATION_ENABLED", "true").lower() != "true":
        raise HTTPException(403, "A criação de contas está temporariamente desativada.")
    username = str(data.get("username", "")).strip().lower()
    password = str(data.get("password", ""))
    if not re.fullmatch(r"[a-z0-9_]{3,20}", username):
        raise HTTPException(422, "O nome deve ter de 3 a 20 caracteres: letras, números ou _.")
    if not 10 <= len(password) <= 128:
        raise HTTPException(422, "A senha deve ter de 10 a 128 caracteres.")
    _rate_limit("register:" + username, 5, 3600)
    user_id = secrets.token_urlsafe(18)
    email = "user+" + hashlib.sha256(username.encode()).hexdigest()[:24] + "@accounts.soundify.invalid"
    conn = db()
    try:
        conn.execute(
            "INSERT INTO users(id,email,password_hash,created_at,username) VALUES(?,?,?,?,?)",
            (user_id, email, _hash_password(password), int(time.time()), username),
        )
        conn.commit()
    except sqlite3.IntegrityError as error:
        raise HTTPException(409, "Este nome de usuário já está em uso.") from error
    finally:
        conn.close()
    return {
        "access_token": _issue(user_id),
        "token_type": "bearer",
        "expires_in": 43200,
        "username": username,
    }


@app.post("/auth/login")
def login(data: dict):
    username = str(data.get("username", "")).strip().lower()
    password = str(data.get("password", ""))
    if not username or not password or len(username) > 254 or len(password) > 128:
        raise HTTPException(401, "Nome de usuário ou senha incorretos.")
    _rate_limit("login:" + username, 10, 900)
    conn = db()
    try:
        row = conn.execute(
            "SELECT id,password_hash,username FROM users WHERE username=? COLLATE NOCASE",
            (username,),
        ).fetchone()
        if row is None and "@" in username:
            row = conn.execute(
                "SELECT id,password_hash,username FROM users WHERE email=? COLLATE NOCASE",
                (username,),
            ).fetchone()
    finally:
        conn.close()
    if row is None or not _verify_password(password, row["password_hash"]):
        raise HTTPException(401, "Nome de usuário ou senha incorretos.")
    return {
        "access_token": _issue(row["id"]),
        "token_type": "bearer",
        "expires_in": 43200,
        "username": row["username"],
    }


@app.get("/auth/me")
def me(user=Depends(_current_user)):
    return {"id": user["id"], "username": user["username"]}


app.include_router(dono_router)
