import base64, hashlib, hmac, json, os, re, secrets, sqlite3, tempfile, time
from pathlib import Path
import httpx
from fastapi import Depends, FastAPI, File, Form, HTTPException, UploadFile
from fastapi.responses import FileResponse, StreamingResponse
from fastapi.security import HTTPAuthorizationCredentials, HTTPBearer

from app import soulx_queue

app = FastAPI(title="SOUNDIFY API", version="0.1.0", docs_url=None, redoc_url=None, openapi_url=None)
auth = HTTPBearer(auto_error=False)
MAX_BYTES = min(60 * 1024 * 1024, int(os.getenv("MAX_UPLOAD_BYTES", "62914560")))
EXT = {".mp3", ".m4a", ".mp4", ".wav", ".aac", ".flac", ".ogg", ".opus", ".webm", ".3gp"}
MIME = {"audio/mpeg", "audio/mp3", "audio/mp4", "audio/x-m4a", "audio/aac", "audio/wav", "audio/x-wav", "audio/flac", "audio/ogg", "audio/opus", "audio/webm", "audio/3gpp", "application/octet-stream"}
RATE = {}

def db():
    p = Path(os.getenv("DATABASE_PATH", "/data/soundify.sqlite3"))
    p.parent.mkdir(parents=True, exist_ok=True)
    c = sqlite3.connect(str(p), timeout=15)
    c.row_factory = sqlite3.Row
    c.execute("PRAGMA foreign_keys=ON")
    c.execute("PRAGMA journal_mode=WAL")
    return c

@app.on_event("startup")
def startup():
    c = db()
    try:
        c.executescript("""
        CREATE TABLE IF NOT EXISTS users(id TEXT PRIMARY KEY,email TEXT UNIQUE NOT NULL COLLATE NOCASE,password_hash TEXT NOT NULL,created_at INTEGER NOT NULL);
        CREATE TABLE IF NOT EXISTS jobs(task_id TEXT PRIMARY KEY,user_id TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,status TEXT NOT NULL,created_at INTEGER NOT NULL,updated_at INTEGER NOT NULL);
        CREATE INDEX IF NOT EXISTS jobs_user_idx ON jobs(user_id,created_at DESC);
        """)
        columns = {row["name"] for row in c.execute("PRAGMA table_info(users)").fetchall()}
        if "username" not in columns:
            c.execute("ALTER TABLE users ADD COLUMN username TEXT")
        # Preserve legacy accounts by deriving a username from the old email local-part.
        rows = c.execute("SELECT id,email FROM users WHERE username IS NULL OR username=''").fetchall()
        for row in rows:
            base = re.sub(r"[^a-z0-9_]", "", row["email"].split("@", 1)[0].lower())[:20] or "usuario"
            candidate = base
            if c.execute("SELECT 1 FROM users WHERE username=? COLLATE NOCASE", (candidate,)).fetchone():
                candidate = (base[:13] + "_" + re.sub(r"[^a-zA-Z0-9]", "", row["id"])[:6]).lower()
            c.execute("UPDATE users SET username=? WHERE id=?", (candidate, row["id"]))
        c.execute("CREATE UNIQUE INDEX IF NOT EXISTS users_username_unique ON users(username COLLATE NOCASE)")
        c.commit()
    finally: c.close()

@app.middleware("http")
async def security_headers(request, call_next):
    r = await call_next(request)
    r.headers.update({"X-Content-Type-Options":"nosniff","X-Frame-Options":"DENY","Cache-Control":"no-store","Referrer-Policy":"no-referrer"})
    return r

def b64e(x): return base64.urlsafe_b64encode(x).rstrip(b"=").decode()
def b64d(x): return base64.urlsafe_b64decode(x + "=" * (-len(x) % 4))
def jwt_secret():
    s = os.getenv("JWT_SECRET", "")
    if len(s) < 32: raise HTTPException(503, "Autenticação ainda não configurada pelo administrador.")
    return s.encode()
def issue(uid):
    now = int(time.time())
    h = b64e(b'{"alg":"HS256","typ":"JWT"}')
    p = b64e(json.dumps({"sub":uid,"iat":now,"exp":now+43200},separators=(",",":")).encode())
    msg = (h+"."+p).encode()
    return h+"."+p+"."+b64e(hmac.new(jwt_secret(),msg,hashlib.sha256).digest())
def decode(token):
    try:
        h,p,s = token.split(".")
        header = json.loads(b64d(h))
        if header.get("alg") != "HS256" or header.get("typ") != "JWT":
            raise ValueError("Unsupported token header")
        expected = b64e(hmac.new(jwt_secret(),(h+"."+p).encode(),hashlib.sha256).digest())
        if not hmac.compare_digest(s,expected):
            raise ValueError("Invalid signature")
        claims = json.loads(b64d(p))
        now = int(time.time())
        issued = int(claims["iat"])
        expires = int(claims["exp"])
        subject = str(claims["sub"]).strip()
        if not subject or issued > now + 60 or expires <= now or expires - issued > 43200:
            raise ValueError("Invalid token claims")
        return subject
    except HTTPException: raise
    except Exception as e: raise HTTPException(401,"Sessão inválida ou expirada.") from e
def hash_password(pw,salt=None):
    salt = salt or secrets.token_bytes(16)
    d = hashlib.scrypt(pw.encode(),salt=salt,n=16384,r=8,p=1,dklen=32)
    return "scrypt$"+b64e(salt)+"$"+b64e(d)
def check_password(pw,stored):
    try:
        scheme,salt,digest=stored.split("$",2)
        actual=hash_password(pw,b64d(salt)).split("$",2)[2]
        return scheme=="scrypt" and hmac.compare_digest(actual,digest)
    except Exception: return False
def rate(key,n,window):
    now=time.time(); bucket=[t for t in RATE.get(key,[]) if now-t<window]
    if len(bucket)>=n: raise HTTPException(429,"Limite temporário atingido.")
    bucket.append(now); RATE[key]=bucket
def current_user(c: HTTPAuthorizationCredentials = Depends(auth)):
    if c is None or c.scheme.lower()!="bearer": raise HTTPException(401,"Autenticação obrigatória.")
    uid=decode(c.credentials); con=db()
    try: row=con.execute("SELECT id,email,username FROM users WHERE id=?",(uid,)).fetchone()
    finally: con.close()
    if row is None: raise HTTPException(401,"Conta não encontrada.")
    return {"id":row["id"],"email":row["email"],"username":row["username"]}
def provider():
    key=os.getenv("SOUNDVERSE_API_KEY","").strip()
    if os.getenv("SOUNDVERSE_ENABLED","false").lower()!="true" or not key:
        raise HTTPException(503,"Integração Soundverse desativada até configuração autorizada.")
    return os.getenv("SOUNDVERSE_BASE_URL","https://apiv2.soundverse.ai").rstrip("/"),key
def enforce_provider_allowlist(user):
    allowed = {item.strip().lower() for item in os.getenv("SOUNDVERSE_ALLOWED_EMAILS", "").split(",") if item.strip()}
    if not allowed or user["email"].lower() not in allowed:
        raise HTTPException(403, "Conta ainda não autorizada para consumir créditos do provedor.")

def find_id(obj,keys):
    if isinstance(obj,dict):
        for k in keys:
            if isinstance(obj.get(k),str) and obj[k].strip(): return obj[k].strip()
        for v in obj.values():
            x=find_id(v,keys)
            if x:return x
    if isinstance(obj,list):
        for v in obj:
            x=find_id(v,keys)
            if x:return x
    return None

def find_output_file_id(obj):
    """Read only generated-output containers; never mistake the uploaded input file for output."""
    if isinstance(obj, dict):
        for key in ("output_file_id", "audio_file_id"):
            value = obj.get(key)
            if isinstance(value, str) and value.strip():
                return value.strip()
        assets = obj.get("assets")
        if isinstance(assets, list):
            for asset in assets:
                if isinstance(asset, dict):
                    value = asset.get("file_id")
                    if isinstance(value, str) and value.strip():
                        return value.strip()
        for key in ("output", "result", "data"):
            if key in obj:
                found = find_output_file_id(obj[key])
                if found:
                    return found
    elif isinstance(obj, list):
        for item in obj:
            found = find_output_file_id(item)
            if found:
                return found
    return None
def owned(task,uid):
    c=db()
    try: row=c.execute("SELECT 1 FROM jobs WHERE task_id=? AND user_id=?",(task,uid)).fetchone()
    finally:c.close()
    if row is None: raise HTTPException(404,"Processamento não encontrado.")

@app.get("/health")
def health(): return {"status":"ok","service":"soundify-api"}

@app.post("/auth/register",status_code=201)
def register(data:dict):
    username=str(data.get("username","")).strip().lower()
    pw=str(data.get("password",""))
    if not re.fullmatch(r"[a-z0-9_]{3,20}", username):
        raise HTTPException(422,"O nome de usuário deve ter de 3 a 20 caracteres: letras, números ou _.")
    if not 10<=len(pw)<=128:
        raise HTTPException(422,"A senha deve ter de 10 a 128 caracteres.")
    rate("register:"+username,5,3600)
    uid=secrets.token_urlsafe(18)
    email="user+"+hashlib.sha256(username.encode()).hexdigest()[:24]+"@accounts.soundify.invalid"
    c=db()
    try:
        c.execute("INSERT INTO users(id,email,password_hash,created_at,username) VALUES (?,?,?,?,?)",
                  (uid,email,hash_password(pw),int(time.time()),username))
        c.commit()
    except sqlite3.IntegrityError as e:
        raise HTTPException(409,"Este nome de usuário já está em uso.") from e
    finally:c.close()
    return {"access_token":issue(uid),"token_type":"bearer","expires_in":43200,"username":username}

@app.post("/auth/login")
def login(data:dict):
    username=str(data.get("username","")).strip().lower()
    pw=str(data.get("password",""))
    rate("login:"+username,10,900)
    c=db()
    try:
        row=c.execute("SELECT id,password_hash,username FROM users WHERE username=? COLLATE NOCASE",(username,)).fetchone()
        if row is None and "@" in username:
            row=c.execute("SELECT id,password_hash,username FROM users WHERE email=? COLLATE NOCASE",(username,)).fetchone()
    finally:c.close()
    if row is None or not check_password(pw,row["password_hash"]):
        raise HTTPException(401,"Nome de usuário ou senha incorretos.")
    return {"access_token":issue(row["id"]),"token_type":"bearer","expires_in":43200,"username":row["username"]}

@app.get("/auth/me")
def me(u=Depends(current_user)):
    return {"id":u["id"],"username":u["username"]}

@app.post("/v1/translations",status_code=202)
async def create_translation(audio:UploadFile=File(...),target_language:str=Form(...),syllable_matched:bool=Form(True),song_style:str=Form(...),u=Depends(current_user)):
    enforce_provider_allowlist(u);base,key=provider(); rate("generation:"+u["id"],max(1,int(os.getenv("MAX_GENERATIONS_PER_HOUR","3"))),3600)
    lang={"pt":"Portuguese","en":"English","es":"Spanish"}.get(target_language.strip().lower())
    if not lang: raise HTTPException(422,"Idioma não suportado.")
    style=song_style.strip()
    if not style: raise HTTPException(422,"Informe o estilo musical e a descrição vocal.")
    filename=Path(audio.filename or "audio").name; mime=(audio.content_type or "application/octet-stream").lower()
    if Path(filename).suffix.lower() not in EXT or mime not in MIME: raise HTTPException(415,"Formato de áudio não suportado.")
    c=db()
    try: active=c.execute("SELECT COUNT(*) n FROM jobs WHERE user_id=? AND status IN ('queued','processing','pending')",(u["id"],)).fetchone()["n"]
    finally:c.close()
    if active>=max(1,int(os.getenv("MAX_ACTIVE_JOBS_PER_USER","1"))): raise HTTPException(429,"Você já possui uma geração em andamento.")
    tmp=tempfile.TemporaryFile(mode="w+b"); size=0
    try:
        while True:
            chunk=await audio.read(1024*1024)
            if not chunk: break
            size+=len(chunk)
            if size>MAX_BYTES: raise HTTPException(413,"Arquivo acima do limite de 60 MiB.")
            tmp.write(chunk)
        if not size: raise HTTPException(422,"Arquivo vazio.")
        tmp.seek(0); headers={"Authorization":"Bearer "+key}
        async with httpx.AsyncClient(timeout=httpx.Timeout(120,connect=20)) as client:
            up=await client.post(base+"/v1/files",headers=headers,files={"file":(filename,tmp,mime)}); up.raise_for_status()
            fid=find_id(up.json(),("file_id","id"))
            if not fid: raise HTTPException(502,"Soundverse não retornou o ID do arquivo.")
            gen=await client.post(base+"/v1/song-translations",headers={**headers,"Idempotency-Key":secrets.token_urlsafe(24)},json={"song_file_id":fid,"target_language":lang,"syllable_matched":syllable_matched,"song_style":style[:100],"license":"royalty_free"})
            gen.raise_for_status(); task=find_id(gen.json(),("task_id","generation_id","id"))
            if not task: raise HTTPException(502,"Soundverse não retornou o ID da tarefa.")
        now=int(time.time()); c=db()
        try:c.execute("INSERT INTO jobs VALUES (?,?,?,?,?)",(task,u["id"],"queued",now,now));c.commit()
        finally:c.close()
        return {"task_id":task,"status":"queued","target_language":lang}
    except httpx.HTTPStatusError as e:
        code=e.response.status_code
        if code==402: raise HTTPException(402,"Provedor recusou a operação por cobrança ou saldo.") from e
        if code==429: raise HTTPException(429,"Limite do provedor atingido.") from e
        raise HTTPException(502,"Falha na comunicação com Soundverse.") from e
    except httpx.HTTPError as e: raise HTTPException(502,"Soundverse indisponível no momento.") from e
    finally:tmp.close();await audio.close()

@app.get("/v1/jobs/{task_id}")
async def get_job(task_id:str,u=Depends(current_user)):
    owned(task_id,u["id"]);enforce_provider_allowlist(u);base,key=provider()
    try:
        async with httpx.AsyncClient(timeout=30) as client:
            r=await client.get(base+"/v1/generations/"+task_id,headers={"Authorization":"Bearer "+key});r.raise_for_status();data=r.json()
            status=(find_id(data,("status","state")) or "processing").lower();fid=find_output_file_id(data);url=None
            if fid and status in {"completed","complete","success","succeeded","done"}:
                f=await client.get(base+"/v1/files/"+fid+"/url",headers={"Authorization":"Bearer "+key});f.raise_for_status();url=find_id(f.json(),("url","signed_url","download_url"))
        c=db()
        try:c.execute("UPDATE jobs SET status=?,updated_at=? WHERE task_id=? AND user_id=?",(status,int(time.time()),task_id,u["id"]));c.commit()
        finally:c.close()
        return {"task_id":task_id,"status":status,"audio_url":url}
    except httpx.HTTPError as e: raise HTTPException(502,"Não foi possível consultar a tarefa no provedor.") from e

@app.get("/v1/jobs/{task_id}/stream")
async def stream_job(task_id:str,u=Depends(current_user)):
    owned(task_id,u["id"]);enforce_provider_allowlist(u);base,key=provider()
    async def events():
        async with httpx.AsyncClient(timeout=httpx.Timeout(None,connect=15)) as client:
            async with client.stream("GET",base+"/v1/generations/"+task_id+"/stream",headers={"Authorization":"Bearer "+key,"Accept":"text/event-stream"}) as r:
                if r.status_code>=400:
                    yield 'event: error\ndata: {"message":"Falha no acompanhamento."}\n\n';return
                async for chunk in r.aiter_text():
                    if chunk:yield chunk
    return StreamingResponse(events(),media_type="text/event-stream",headers={"Cache-Control":"no-cache","X-Accel-Buffering":"no"})


async def _persist_audio_upload(upload: UploadFile, destination: Path) -> int:
    try:
        filename = Path(upload.filename or "").name
        extension = Path(filename).suffix.lower()
        mime = (upload.content_type or "application/octet-stream").lower()
        if extension not in EXT or mime not in MIME:
            raise HTTPException(415, "Formato de áudio não suportado.")
        total = 0
        with destination.open("xb") as output:
            while True:
                chunk = await upload.read(1024 * 1024)
                if not chunk:
                    break
                total += len(chunk)
                if total > MAX_BYTES:
                    raise HTTPException(413, "Arquivo acima do limite de 60 MiB.")
                output.write(chunk)
        if total == 0:
            raise HTTPException(422, "Arquivo de áudio vazio.")
        return total
    except Exception:
        destination.unlink(missing_ok=True)
        raise
    finally:
        await upload.close()
@app.post("/v1/voice-conversions", status_code=202)
async def create_voice_conversion(
    reference_audio: UploadFile = File(...),
    audio: UploadFile = File(...),
    u=Depends(current_user),
):
    """Queue SoulX-Singer-SVC voice conversion; source lyrics and melody are preserved."""
    if os.getenv("SOULX_ENABLED", "false").lower() != "true":
        raise HTTPException(503, "SoulX está desativado até o worker e os modelos CUDA serem configurados.")
    if os.getenv("SOULX_DEVICE", "cuda").lower() != "cuda":
        raise HTTPException(503, "O worker SoulX exige CUDA nesta configuração.")
    if soulx_queue.count_active(u["id"]) >= max(1, int(os.getenv("MAX_ACTIVE_JOBS_PER_USER", "1"))):
        raise HTTPException(429, "Você já possui um processamento SoulX em andamento.")

    task_id = "sx_" + secrets.token_hex(16)
    jobs_root = Path(os.getenv("SOULX_JOBS_DIR", "/data/soulx-jobs")).resolve()
    job_dir = jobs_root / task_id
    job_dir.mkdir(parents=True, mode=0o700, exist_ok=False)
    reference_extension = Path(reference_audio.filename or "").suffix.lower()
    source_extension = Path(audio.filename or "").suffix.lower()
    reference_path = job_dir / ("reference" + reference_extension)
    source_path = job_dir / ("source" + source_extension)
    workspace_path = job_dir / "workspace"

    try:
        await _persist_audio_upload(reference_audio, reference_path)
        await _persist_audio_upload(audio, source_path)
        try:
            soulx_queue.enqueue(
                task_id=task_id,
                user_id=u["id"],
                reference_path=str(reference_path),
                source_path=str(source_path),
                workspace_path=str(workspace_path),
                max_active=max(1, int(os.getenv("MAX_ACTIVE_JOBS_PER_USER", "1"))),
                max_per_hour=max(1, int(os.getenv("MAX_GENERATIONS_PER_HOUR", "3"))),
            )
        except soulx_queue.ActiveJobLimitExceeded as error:
            raise HTTPException(429, "Você já possui um processamento SoulX em andamento.") from error
        except soulx_queue.GenerationRateLimitExceeded as error:
            raise HTTPException(429, "Limite horário de processamentos SoulX atingido.") from error
    except Exception:
        import shutil
        shutil.rmtree(job_dir, ignore_errors=True)
        raise

    return {
        "task_id": task_id,
        "status": "queued",
        "engine": "soulx-singer-svc",
        "mode": "voice_conversion",
        "lyrics_preserved": True,
        "translates_lyrics": False,
    }


@app.get("/v1/voice-conversions/{task_id}")
def get_voice_conversion(task_id: str, u=Depends(current_user)):
    job = soulx_queue.get_owned(task_id, u["id"])
    if job is None:
        raise HTTPException(404, "Processamento não encontrado.")
    result = {
        "task_id": job["task_id"],
        "status": job["status"],
        "created_at": job["created_at"],
        "updated_at": job["updated_at"],
        "lyrics_preserved": True,
        "translates_lyrics": False,
    }
    if job["status"] == "completed":
        result["audio_url"] = f"/v1/voice-conversions/{task_id}/audio"
    elif job["status"] == "failed":
        result["error"] = job["error_message"] or "O processamento SoulX falhou."
    return result


@app.get("/v1/voice-conversions/{task_id}/audio")
def download_voice_conversion(task_id: str, u=Depends(current_user)):
    job = soulx_queue.get_owned(task_id, u["id"])
    if job is None:
        raise HTTPException(404, "Processamento não encontrado.")
    if job["status"] != "completed" or not job["result_path"]:
        raise HTTPException(409, "O áudio ainda não está pronto.")
    output = Path(job["result_path"]).resolve()
    if not output.is_file():
        raise HTTPException(410, "O arquivo final não está mais disponível.")
    return FileResponse(
        str(output),
        media_type="audio/wav",
        filename=f"soundify-{task_id}.wav",
        headers={"Cache-Control": "no-store", "X-Content-Type-Options": "nosniff"},
    )


# Persistent shared media library; owner-only mutations are enforced server-side.
from app.dono_library import router as dono_router
app.include_router(dono_router)
