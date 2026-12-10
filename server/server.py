import asyncio
import datetime
import json
import os
import secrets
import shutil
import smtplib
import time
import urllib.request
import uuid
from email.message import EmailMessage
from pathlib import Path

import firebase_admin
from fastapi import Depends, FastAPI, HTTPException, Request
from fastapi.responses import FileResponse
from firebase_admin import auth, credentials, db, messaging
from pydantic import BaseModel

MAX_FILE = 300 * 1024 * 1024
MAX_CHUNK = 17 * 1024 * 1024
DATA_DIR = Path(os.environ.get("FCOM_DATA_DIR", r"D:\FComData"))
FILES_DIR = DATA_DIR / "files"
FILES_DIR.mkdir(parents=True, exist_ok=True)

firebase_admin.initialize_app(
    credentials.Certificate(os.environ["FCOM_SERVICE_ACCOUNT"]),
    {"databaseURL": os.environ["FCOM_DB_URL"]},
)

app = FastAPI()
codes: dict[str, dict] = {}


def current_uid(request: Request) -> str:
    header = request.headers.get("Authorization", "")
    if not header.startswith("Bearer "):
        raise HTTPException(401)
    try:
        return auth.verify_id_token(header[7:])["uid"]
    except Exception:
        raise HTTPException(401)


def display_name(uid: str) -> str:
    profile = db.reference(f"users/{uid}/p").get() or {}
    return profile.get("name") or profile.get("code") or "FCom"


def push(uid: str, data: dict, ttl: int = 3600) -> bool:
    token = db.reference(f"users/{uid}/fcm").get()
    if not token:
        return False
    message = messaging.Message(
        data={k: str(v) for k, v in data.items()},
        token=token,
        android=messaging.AndroidConfig(priority="high", ttl=datetime.timedelta(seconds=ttl)),
    )
    try:
        messaging.send(message)
        return True
    except (messaging.UnregisteredError, messaging.SenderIdMismatchError):
        db.reference(f"users/{uid}/fcm").delete()
        return False
    except Exception:
        return False


def is_blocked(receiver: str, sender: str) -> bool:
    return db.reference(f"users/{receiver}/blocked/{sender}").get() is not None


@app.get("/health")
def health():
    return {"ok": True}


class CodeBody(BaseModel):
    code: str = ""


@app.post("/auth/send-code")
def send_code(uid: str = Depends(current_uid)):
    record = auth.get_user(uid)
    if not record.email:
        raise HTTPException(400)
    old = codes.get(uid)
    if old and time.time() - old["sent"] < 30:
        raise HTTPException(429)
    code = f"{secrets.randbelow(1000000):06d}"
    codes[uid] = {"code": code, "sent": time.time(), "exp": time.time() + 600, "tries": 0}
    msg = EmailMessage()
    msg["Subject"] = "FCom təsdiq kodu"
    msg["From"] = os.environ["FCOM_SMTP_USER"]
    msg["To"] = record.email
    msg.set_content(f"FCom təsdiq kodunuz: {code}\nKod 10 dəqiqə etibarlıdır.")
    host = os.environ.get("FCOM_SMTP_HOST", "smtp.gmail.com")
    with smtplib.SMTP_SSL(host, 465, timeout=20) as smtp:
        smtp.login(os.environ["FCOM_SMTP_USER"], os.environ["FCOM_SMTP_PASS"])
        smtp.send_message(msg)
    return {"ok": True}


@app.post("/auth/verify-code")
def verify_code(body: CodeBody, uid: str = Depends(current_uid)):
    entry = codes.get(uid)
    if not entry or time.time() > entry["exp"] or entry["tries"] >= 5:
        raise HTTPException(400)
    entry["tries"] += 1
    if not secrets.compare_digest(entry["code"], body.code.strip()):
        raise HTTPException(400)
    auth.update_user(uid, email_verified=True)
    codes.pop(uid, None)
    return {"ok": True}


class StartBody(BaseModel):
    name: str
    size: int


def meta_path(file_id: str) -> Path:
    if not file_id.isalnum():
        raise HTTPException(400)
    return FILES_DIR / file_id / "meta.json"


def load_meta(file_id: str) -> dict:
    path = meta_path(file_id)
    if not path.exists():
        raise HTTPException(404)
    return json.loads(path.read_text(encoding="utf-8"))


@app.post("/files/start")
def files_start(body: StartBody, uid: str = Depends(current_uid)):
    if body.size <= 0 or body.size > MAX_FILE:
        raise HTTPException(413)
    file_id = uuid.uuid4().hex
    folder = FILES_DIR / file_id
    folder.mkdir(parents=True)
    meta = {"owner": uid, "name": body.name[:200], "size": body.size, "done": False, "ts": time.time()}
    (folder / "meta.json").write_text(json.dumps(meta), encoding="utf-8")
    return {"id": file_id}


@app.put("/files/{file_id}/chunk/{index}")
async def files_chunk(file_id: str, index: int, request: Request, uid: str = Depends(current_uid)):
    meta = load_meta(file_id)
    if meta["owner"] != uid or meta["done"] or index < 0 or index > 40:
        raise HTTPException(403)
    data = await request.body()
    if len(data) > MAX_CHUNK:
        raise HTTPException(413)
    (FILES_DIR / file_id / f"chunk_{index:04d}").write_bytes(data)
    return {"ok": True}


@app.post("/files/{file_id}/finish")
def files_finish(file_id: str, uid: str = Depends(current_uid)):
    meta = load_meta(file_id)
    if meta["owner"] != uid or meta["done"]:
        raise HTTPException(403)
    folder = FILES_DIR / file_id
    parts = sorted(folder.glob("chunk_*"))
    total = sum(p.stat().st_size for p in parts)
    if not parts or total != meta["size"]:
        raise HTTPException(400)
    with open(folder / "blob", "wb") as out:
        for part in parts:
            with open(part, "rb") as src:
                shutil.copyfileobj(src, out, 1024 * 1024)
            part.unlink()
    meta["done"] = True
    (folder / "meta.json").write_text(json.dumps(meta), encoding="utf-8")
    return {"ok": True}


@app.get("/files/{file_id}")
def files_get(file_id: str, uid: str = Depends(current_uid)):
    meta = load_meta(file_id)
    blob = FILES_DIR / file_id / "blob"
    if not meta["done"] or not blob.exists():
        raise HTTPException(404)
    return FileResponse(blob, filename=meta["name"], media_type="application/octet-stream")


class NotifyBody(BaseModel):
    conv: str
    group: bool = False
    preview: str = ""


@app.post("/notify")
def notify(body: NotifyBody, uid: str = Depends(current_uid)):
    sender = display_name(uid)
    base = {"type": "msg", "conv": body.conv, "preview": body.preview[:120], "from": uid, "fromName": sender}
    if body.group:
        members = db.reference(f"groups/{body.conv}/members").get() or {}
        if uid not in members:
            raise HTTPException(403)
        title = (db.reference(f"groups/{body.conv}/meta/name").get() or "Qrup")
        for member in members:
            if member != uid:
                push(member, {**base, "group": "1", "title": title})
    else:
        parts = body.conv.split("_")
        if len(parts) != 2 or uid not in parts:
            raise HTTPException(403)
        other = parts[1] if parts[0] == uid else parts[0]
        if not is_blocked(other, uid):
            push(other, {**base, "group": "0", "title": sender})
    return {"ok": True}


class CallBody(BaseModel):
    callId: str
    action: str


@app.post("/call")
def call_signal(body: CallBody, uid: str = Depends(current_uid)):
    node = db.reference(f"calls/{body.callId}").get()
    if not node:
        raise HTTPException(404)
    caller, callee = node.get("caller"), node.get("callee")
    if uid not in (caller, callee):
        raise HTTPException(403)
    if body.action == "ring":
        if uid != caller or node.get("state") != "ringing":
            raise HTTPException(400)
        if is_blocked(callee, caller):
            raise HTTPException(403)
        sent = push(
            callee,
            {
                "type": "call",
                "callId": body.callId,
                "name": display_name(caller),
                "video": "1" if node.get("video") else "0",
            },
            ttl=45,
        )
        if not sent:
            raise HTTPException(404)
    elif body.action == "end":
        other = callee if uid == caller else caller
        push(other, {"type": "call_end", "callId": body.callId}, ttl=30)
    else:
        raise HTTPException(400)
    return {"ok": True}


def fetch_json(url: str, token: str, payload: dict) -> dict:
    req = urllib.request.Request(
        url,
        data=json.dumps(payload).encode(),
        headers={"Authorization": f"Bearer {token}", "Content-Type": "application/json"},
    )
    with urllib.request.urlopen(req, timeout=10) as r:
        return json.loads(r.read())


@app.get("/ice")
def ice(uid: str = Depends(current_uid)):
    servers = [{"urls": ["stun:stun.l.google.com:19302", "stun:stun.cloudflare.com:3478"]}]
    key_id = os.environ.get("FCOM_CF_TURN_KEY_ID")
    key_token = os.environ.get("FCOM_CF_TURN_API_TOKEN")
    turn_url = os.environ.get("FCOM_TURN_URL")
    if key_id and key_token:
        try:
            url = f"https://rtc.live.cloudflare.com/v1/turn/keys/{key_id}/credentials/generate-ice-servers"
            data = fetch_json(url, key_token, {"ttl": 7200}).get("iceServers", [])
            data = data if isinstance(data, list) else [data]
            for item in data:
                item["urls"] = [u for u in item.get("urls", []) if ":53" not in u]
                if "username" in item:
                    servers.append(item)
        except Exception:
            pass
    elif turn_url:
        servers.append(
            {
                "urls": [u.strip() for u in turn_url.split(",")],
                "username": os.environ.get("FCOM_TURN_USER", ""),
                "credential": os.environ.get("FCOM_TURN_PASS", ""),
            }
        )
    return {"iceServers": servers}


def cleanup_sync():
    now_ms = int(time.time() * 1000)
    node = db.reference("calls").get() or {}
    for key, value in node.items():
        if now_ms - int((value or {}).get("ts", 0) or 0) > 3600 * 1000:
            db.reference(f"calls/{key}").delete()
    statuses = db.reference("statuses").get() or {}
    for owner, items in statuses.items():
        for sid, item in (items or {}).items():
            if int((item or {}).get("exp", 0) or 0) < now_ms:
                db.reference(f"statuses/{owner}/{sid}").delete()
    for folder in FILES_DIR.iterdir():
        meta = folder / "meta.json"
        if meta.exists():
            data = json.loads(meta.read_text(encoding="utf-8"))
            if not data["done"] and time.time() - data["ts"] > 86400:
                shutil.rmtree(folder, ignore_errors=True)


async def cleanup_loop():
    while True:
        try:
            await asyncio.get_running_loop().run_in_executor(None, cleanup_sync)
        except Exception:
            pass
        await asyncio.sleep(1800)


@app.on_event("startup")
async def startup():
    asyncio.create_task(cleanup_loop())