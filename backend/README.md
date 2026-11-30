# SOUNDIFY backend

FastAPI service for authenticated audio uploads and Soundverse song-translation jobs.

## Local run

Python 3.11+ is recommended.

```bash
python -m venv .venv
source .venv/bin/activate
pip install -r requirements.txt
export JWT_SECRET="$(python -c 'import secrets; print(secrets.token_urlsafe(48))')"
export DATABASE_PATH="./data/soundify.sqlite3"
uvicorn app.main:app --reload --host 127.0.0.1 --port 8000
```

Health check: `GET /health`.

## API

- `POST /auth/register` — requires `REGISTRATION_ENABLED=true`; JSON `{"email":"...","password":"..." }`; password minimum 10 characters.
- `POST /auth/login` — returns a 12-hour bearer token.
- `GET /auth/me` — current account.
- `POST /v1/translations` — multipart fields: `audio`, `target_language` (`pt`, `en`, `es`), `syllable_matched`, `song_style` (obrigatório).
- `GET /v1/jobs/{task_id}` — job state and short-lived output URL after completion.
- `GET /v1/jobs/{task_id}/stream` — provider SSE stream.

All job reads are scoped to the authenticated owner. Audio uploads are size-limited to 60 MiB, written to a temporary file, forwarded to the provider, then removed from this service.

## Railway deployment

Set the service root directory to `/backend` and start command to:

```bash
uvicorn app.main:app --host 0.0.0.0 --port $PORT
```

Attach a persistent Railway volume at `/data` before accepting real accounts. Set `DATABASE_PATH=/data/soundify.sqlite3`.

Required variables:
- `JWT_SECRET`: cryptographically random secret, at least 32 characters.
- `DATABASE_PATH=/data/soundify.sqlite3`.

Provider variables (leave disabled until an authorized adult reviews billing and configures the account):
- `REGISTRATION_ENABLED=false` (open registration stays closed by default).\n- `SOUNDVERSE_ENABLED=false`
- `SOUNDVERSE_API_KEY`: set privately in Railway Variables; never commit it or put it in the APK.
- `SOUNDVERSE_ALLOWED_EMAILS`: comma-separated exact account emails allowed to spend provider credits. Empty means nobody is allowed.
- `SOUNDVERSE_BASE_URL=https://apiv2.soundverse.ai`

Safety controls:
- Provider usage is disabled by default and also requires an explicit email allowlist.
- Per-account generation and active-job limits are applied.
- Authentication uses scrypt password hashes and signed expiring bearer tokens.
- No provider API key is returned to the Android client.
- Rate counters are process-local in this first deployment; use a shared store before scaling to multiple replicas.
- Email verification, password reset, admin account management, and production abuse monitoring are not implemented yet. Keep provider generation disabled until those controls and persistent storage are reviewed.

## Current integration boundary

The Android app does not yet call these authentication or translation endpoints. The backend source is a first implementation on `feature/ai-language`; it is not a deployed or device-tested feature. Provider calls remain disabled by default. No paid Soundverse generation has been submitted.
