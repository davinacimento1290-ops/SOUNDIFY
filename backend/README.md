# SOUNDIFY API

FastAPI backend for Soundify username accounts and the shared DONO media library.

## Deploy on Railway

- Set the service root directory to \`/backend\`.
- Start command: \`uvicorn app.main:app --host 0.0.0.0 --port $PORT\`.
- Attach a persistent volume mounted at \`/data\`.
- Set \`DATABASE_PATH=/data/soundify.sqlite3\` and \`DONO_STORAGE_DIR=/data/dono\`.
- Set \`JWT_SECRET\` and \`DONO_SETUP_TOKEN\` to independent random secrets of at least 32 characters.
- Set \`REGISTRATION_ENABLED=true\` while account registration should be available.

The API exposes:
- \`POST /auth/register\` and \`POST /auth/login\` using username + password.
- \`GET /auth/me\` for the current Soundify account.
- \`GET /dono/files\` for the shared media catalog (regular accounts).
- \`GET /dono/files/{id}/stream\` for authenticated playback.
- \`POST /dono/files\`, \`PATCH /dono/files/{id}\`, and \`DELETE /dono/files/{id}\` for owner-only library changes.
- \`POST /dono/auth/login\` for the separate owner password session.

## Provisioning the DONO owner

The owner is provisioned once through the protected \`POST /dono/setup\` endpoint using the private \`X-DONO-Setup-Token\` header. The setup request stores an internal email record and an owner password. The Android owner login asks only for the owner password; it does not ask for an email. Never put the setup token in the APK or commit it to Git.

## Local tests

\`\`\`bash
python -m venv .venv
source .venv/bin/activate
pip install -r requirements-dev.txt
PYTHONPATH=. pytest -q
\`\`\`

The SQLite database and DONO files must live on persistent storage. Without a persistent volume, accounts and shared uploads can be lost when the service is redeployed.
