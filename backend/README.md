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
- `REGISTRATION_ENABLED=false` (open registration stays closed by default).
- `SOUNDVERSE_ENABLED=false`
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


## SoulX-Singer-SVC worker (separate GPU process)

The backend now includes an isolated, persistent job queue for the official
SoulX-Singer-SVC audio-to-audio voice-conversion path.

- `POST /v1/voice-conversions` — authenticated multipart upload with
  `reference_audio` (a clean, authorized reference vocal) and `audio`
  (the source song or vocal).
- `GET /v1/voice-conversions/{task_id}` — owner-scoped persistent status.
- `GET /v1/voice-conversions/{task_id}/audio` — owner-scoped WAV download after completion.
- `python -m app.soulx_worker` — separate worker process that claims jobs
  atomically from SQLite and runs the upstream preprocess + SVC inference commands.

**Important capability boundary:** SVC changes the singing voice timbre while
preserving the source lyrics and melody. It does not translate lyrics into a
different language. The existing `/v1/translations` Soundverse route remains
separate and disabled unless explicitly configured. The new SoulX route does
not call Soundverse or consume its credits.

### Worker requirements

The worker must run in the official SoulX-Singer Python 3.10 environment with
the upstream repository and both pretrained model repositories installed:

- `Soul-AILab/SoulX-Singer` (SVC checkpoint)
- `Soul-AILab/SoulX-Singer-Preprocess` (preprocessing checkpoints)

The worker requires a CUDA GPU. A CPU-only backend instance is not an inference
worker. The API and worker must share the same persistent `/data` volume so
both can access the SQLite database and job files.

Example worker command, from the `backend/` directory:

```bash
PYTHONPATH=. SOULX_ROOT=/opt/SoulX-Singer python -m app.soulx_worker
```

Configure these variables only after the GPU worker and model files have been
installed and checked:

- `SOULX_ENABLED=true` (otherwise API requests fail closed with HTTP 503).
- `SOULX_DEVICE=cuda`
- `SOULX_ROOT=/opt/SoulX-Singer`
- `SOULX_JOBS_DIR=/data/soulx-jobs`
- `SOULX_PREPROCESS_LANGUAGE=English`
- `SOULX_JOB_TIMEOUT_SECONDS=7200`

Do not enable the endpoint until a worker is running and has access to the
same persistent volume. Use only reference recordings for which the account
holder has permission and consent. Uploaded source/reference files are deleted
by the worker after success or failure; the generated WAV is retained for the
owner to download.

### Verification

Backend unit tests cover the queue's persistence, ownership isolation, active
job accounting, SVC command construction, CUDA fail-closed behavior, and
missing-model detection:

```bash
pip install -r requirements-dev.txt
PYTHONPATH=. pytest -q
```

This implementation now includes the Android two-audio SVC workflow (clean reference vocal + source song), authenticated upload, status polling, protected WAV download, and in-app playback. The Android app has not yet been verified on a physical device. No GPU worker has been deployed, and no real model inference has been run in this repository's environment.


## SoulX-Singer-SVS translated-singing runtime (separate from SVC)

A separate SVS runtime adapter now exists at `app/soulx_svs_runtime.py`.
It uses the official Singing Voice Synthesis entry point (`cli.inference`),
not the SVC entry point (`cli.inference_svc`).

Current runtime stages:
1. Preprocess a clean, authorized target-language voice prompt.
2. Separate the source song into vocal and accompaniment and extract note metadata.
3. Accept one reviewed translated lyric segment for each extracted source segment.
4. Convert English words into SoulX English phoneme tokens and create a draft syllable-to-note alignment while retaining each segment's overall timing and source pitch contour.
5. Run official score-conditioned SVS and mix the generated vocal with the original accompaniment.

**Hard limitations:** the official phoneme/G2P inventory contains English, Mandarin and Cantonese, but no Portuguese G2P. Therefore this SVS adapter currently rejects `pt` rather than generating invalid Portuguese phonemes. English is the only enabled target in this adapter. Automatic syllable-to-note alignment is a draft and needs human review; it is not a claim of perfect prosody.

The runtime is currently a tested-by-CI Python module, not yet exposed through an authenticated API queue or Android generation flow. It has not run a real model inference because the model checkpoints and CUDA worker are not installed in this repository environment. Do not enable it in production or describe it as end-to-end translation until the review workflow, queue/worker, GPU execution and real audio quality tests are complete.

Official upstream references:
- https://github.com/Soul-AILab/SoulX-Singer
- https://github.com/Soul-AILab/SoulX-Singer/blob/main/preprocess/README.md
- https://github.com/Soul-AILab/SoulX-Singer/blob/main/cli/inference.py

