"""Aurio server: accounts, email codes and live Listen Together rooms.

Run ONE process only (uvicorn's default): live room connections are kept in memory.
"""
import asyncio
import hashlib
import json
import logging
import os
import secrets
import time
from collections import defaultdict, deque
from contextlib import asynccontextmanager
from datetime import datetime, timedelta, timezone
from pathlib import Path

from argon2 import PasswordHasher
from argon2.exceptions import Argon2Error
from fastapi import Depends, FastAPI, Header, HTTPException, WebSocket, WebSocketDisconnect
from google.auth.transport import requests as google_requests
from google.oauth2 import id_token as google_id_token
from pydantic import BaseModel, Field
from pymongo import AsyncMongoClient
from pymongo.errors import DuplicateKeyError

import mailer

log = logging.getLogger("aurio")

env_file = Path(__file__).with_name(".env")
if env_file.exists():
    for line in env_file.read_text(encoding="utf-8").splitlines():
        if "=" in line and not line.lstrip().startswith("#"):
            key, value = line.split("=", 1)
            os.environ.setdefault(key.strip(), value.strip())

CODE_MINUTES = 10
CODE_TRIES = 5
SESSION_DAYS = 90
HOST_GRACE_SECONDS = float(os.getenv("HOST_GRACE_SECONDS", "90"))
EMAIL = r"^[^@\s]{1,64}@[^@\s]{1,190}\.[^@\s]{2,24}$"

hasher = PasswordHasher()
DUMMY_HASH = hasher.hash("nobody")
db = None


def now() -> datetime:
    return datetime.now(timezone.utc)


def now_ms() -> int:
    return time.time_ns() // 1_000_000


def digest(text: str) -> str:
    return hashlib.sha256(text.encode()).hexdigest()


@asynccontextmanager
async def lifespan(_: FastAPI):
    global db
    client = AsyncMongoClient(os.environ["MONGODB_URI"], serverSelectionTimeoutMS=8000, tz_aware=True)
    db = client[os.getenv("MONGODB_DB", "aurio")]
    await db.users.create_index("email", unique=True)
    await db.sessions.create_index("expires", expireAfterSeconds=0)
    await db.codes.create_index("expires", expireAfterSeconds=0)
    await db.rooms.create_index("code", unique=True)
    await db.rooms.create_index("host_id")
    await db.messages.create_index([("room_id", 1), ("at", 1)])
    await db.messages.create_index("at", expireAfterSeconds=2 * 86400)
    cleaner = asyncio.create_task(sweep_rooms())
    yield
    cleaner.cancel()
    await client.close()


app = FastAPI(title="Aurio", lifespan=lifespan, docs_url=None, redoc_url=None, openapi_url=None)

# ---------------------------------------------------------------- limits

_hits: dict[str, deque] = defaultdict(deque)


def limit(key: str, count: int, seconds: int) -> None:
    if len(_hits) > 20_000:
        _hits.clear()
    seen, t = _hits[key], time.monotonic()
    while seen and seen[0] < t - seconds:
        seen.popleft()
    if len(seen) >= count:
        raise HTTPException(429, "Too many tries. Please wait a few minutes.")
    seen.append(t)


# ---------------------------------------------------------------- accounts

class CodeRequest(BaseModel):
    email: str = Field(pattern=EMAIL)
    purpose: str = Field(default="signup", pattern="^(signup|reset)$")


class CodePassword(BaseModel):
    email: str = Field(pattern=EMAIL)
    code: str = Field(pattern=r"^\d{6}$")
    password: str = Field(min_length=8, max_length=128)


class Login(BaseModel):
    email: str = Field(max_length=256)
    password: str = Field(max_length=128)


class GoogleLogin(BaseModel):
    id_token: str = Field(max_length=8192)


class Profile(BaseModel):
    display_name: str | None = Field(default=None, min_length=1, max_length=60)
    username: str | None = Field(default=None, max_length=40)
    bio: str | None = Field(default=None, max_length=200)
    phone: str | None = Field(default=None, max_length=30)


def public_user(u: dict) -> dict:
    return {
        "id": u["_id"], "email": u["email"], "display_name": u["display_name"],
        "photo_url": u.get("photo_url", ""), "username": u.get("username", ""),
        "bio": u.get("bio", ""), "phone": u.get("phone", ""),
        "is_google": bool(u.get("google_sub")), "created_at": u["created"].isoformat(),
    }


async def new_session(user: dict) -> dict:
    token = secrets.token_urlsafe(32)
    await db.sessions.insert_one(
        {"_id": digest(token), "user_id": user["_id"], "expires": now() + timedelta(days=SESSION_DAYS)})
    return {"token": token, "user": public_user(user)}


async def user_from_token(authorization: str | None) -> dict | None:
    if not authorization or not authorization.startswith("Bearer "):
        return None
    session = await db.sessions.find_one({"_id": digest(authorization[7:]), "expires": {"$gt": now()}})
    return await db.users.find_one({"_id": session["user_id"]}) if session else None


async def current_user(authorization: str | None = Header(default=None)) -> dict:
    user = await user_from_token(authorization)
    if not user:
        raise HTTPException(401, "Please sign in again")
    return user


async def make_user(email: str, name: str, **extra) -> dict:
    user = {
        "_id": secrets.token_hex(12), "email": email, "display_name": name[:60] or "Listener",
        "username": "@" + email.split("@")[0], "bio": "", "phone": "", "photo_url": "",
        "created": now(), **extra,
    }
    await db.users.insert_one(user)
    return user


async def use_code(email: str, purpose: str, code: str) -> None:
    """Checks a code. Each try is counted before comparing, so guesses cannot race."""
    entry = await db.codes.find_one_and_update(
        {"_id": f"{purpose}:{email}", "tries": {"$lt": CODE_TRIES}, "expires": {"$gt": now()}},
        {"$inc": {"tries": 1}})
    if not entry:
        raise HTTPException(400, "This code has expired. Please ask for a new one.")
    if not secrets.compare_digest(entry["hash"], digest(f"{email}:{code}")):
        raise HTTPException(400, "That code is not right. Please check it and try again.")
    if not (await db.codes.delete_one({"_id": entry["_id"], "hash": entry["hash"]})).deleted_count:
        raise HTTPException(400, "This code was already used.")


@app.post("/auth/code")
async def send_code(body: CodeRequest):
    email = body.email.strip().lower()
    limit(f"code:{email}", 4, 900)
    limit("code:all", 200, 3600)
    exists = await db.users.find_one({"email": email}, {"_id": 1})
    if body.purpose == "signup" and exists:
        raise HTTPException(409, "An account with this email already exists. Please sign in.")
    if body.purpose == "reset" and not exists:
        return {"ok": True}  # same answer either way, so nobody can test which emails have accounts
    code = f"{secrets.randbelow(1_000_000):06d}"
    await db.codes.replace_one(
        {"_id": f"{body.purpose}:{email}"},
        {"hash": digest(f"{email}:{code}"), "tries": 0, "expires": now() + timedelta(minutes=CODE_MINUTES)},
        upsert=True)
    try:
        await mailer.send_code(email, code, body.purpose)
    except mailer.MailNotSetUp:
        raise HTTPException(503, "Email codes are not ready yet. Please continue with Google.")
    except mailer.MailError as e:
        log.error("code email failed: %s", e)
        raise HTTPException(503, "We could not send the email. Please try again in a minute.")
    return {"ok": True}


async def quietly(job) -> None:
    try:
        await job
    except Exception as e:  # a missing "welcome" email must never break sign-up
        log.warning("email not sent: %s", e)


_jobs: set[asyncio.Task] = set()


def background(job) -> None:
    task = asyncio.create_task(job)
    _jobs.add(task)
    task.add_done_callback(_jobs.discard)


@app.post("/auth/register")
async def register(body: CodePassword):
    email = body.email.strip().lower()
    await use_code(email, "signup", body.code)
    password = await asyncio.to_thread(hasher.hash, body.password)
    try:
        user = await make_user(email, email.split("@")[0].capitalize(), password=password)
    except DuplicateKeyError:
        raise HTTPException(409, "An account with this email already exists. Please sign in.")
    background(quietly(mailer.send_welcome(email, user["display_name"])))
    return await new_session(user)


@app.post("/auth/login")
async def login(body: Login):
    email = body.email.strip().lower()
    limit(f"login:{email}", 10, 900)
    user = await db.users.find_one({"email": email})
    stored = (user or {}).get("password") or DUMMY_HASH
    try:
        await asyncio.to_thread(hasher.verify, stored, body.password)
        ok = stored is not DUMMY_HASH
    except Argon2Error:
        ok = False
    if not ok:
        raise HTTPException(401, "Invalid email or password")
    return await new_session(user)


@app.post("/auth/google")
async def google(body: GoogleLogin):
    try:
        info = await asyncio.to_thread(
            google_id_token.verify_oauth2_token, body.id_token, google_requests.Request(),
            os.environ["GOOGLE_WEB_CLIENT_ID"], 10)
    except Exception:
        raise HTTPException(401, "Google sign-in could not be checked. Please try again.")
    if not info.get("email_verified"):
        raise HTTPException(401, "This Google email is not verified")
    email = info["email"].lower()
    user = await db.users.find_one({"email": email})
    if not user:
        try:
            user = await make_user(email, info.get("name") or email.split("@")[0],
                                   google_sub=info["sub"], photo_url=info.get("picture", ""))
        except DuplicateKeyError:
            user = await db.users.find_one({"email": email})
    elif not user.get("google_sub"):
        await db.users.update_one({"_id": user["_id"]}, {"$set": {"google_sub": info["sub"]}})
        user["google_sub"] = info["sub"]
    return await new_session(user)


@app.post("/auth/reset")
async def reset(body: CodePassword):
    email = body.email.strip().lower()
    await use_code(email, "reset", body.code)
    password = await asyncio.to_thread(hasher.hash, body.password)
    user = await db.users.find_one_and_update({"email": email}, {"$set": {"password": password}})
    if not user:
        raise HTTPException(400, "This code has expired. Please ask for a new one.")
    await db.sessions.delete_many({"user_id": user["_id"]})
    background(quietly(mailer.send_password_changed(email)))
    return await new_session(user)


@app.post("/auth/logout")
async def logout(authorization: str | None = Header(default=None)):
    if authorization and authorization.startswith("Bearer "):
        await db.sessions.delete_one({"_id": digest(authorization[7:])})
    return {"ok": True}


@app.get("/me")
async def me(user: dict = Depends(current_user)):
    return public_user(user)


@app.patch("/me")
async def update_me(body: Profile, user: dict = Depends(current_user)):
    changes = body.model_dump(exclude_none=True)
    if changes:
        await db.users.update_one({"_id": user["_id"]}, {"$set": changes})
    return public_user({**user, **changes})


@app.api_route("/health", methods=["GET", "HEAD"])
async def health():
    await db.command("ping")
    return {"ok": True, "email": mailer.configured()}


# ---------------------------------------------------------------- rooms

class NewRoom(BaseModel):
    name: str = Field(default="", max_length=60)
    is_public: bool = True
    tags: list[str] = Field(default_factory=list, max_length=8)


class Live:
    """The people connected to one room right now, and what the host is playing."""

    def __init__(self, host_id: str):
        self.host_id = host_id
        self.people: dict[str, tuple[WebSocket, dict]] = {}
        self.state: dict | None = None
        self.host_left = time.monotonic()

    def listing(self) -> list[dict]:
        rows = [{
            "id": uid, "user_id": uid, "user_name": u["display_name"], "avatar_url": u.get("photo_url", ""),
            "is_host": uid == self.host_id, "is_online": True,
        } for uid, (_, u) in self.people.items()]
        return sorted(rows, key=lambda r: not r["is_host"])

    async def send(self, message: dict, skip: str = "") -> None:
        text = json.dumps(message)

        async def one(ws: WebSocket):
            try:
                await asyncio.wait_for(ws.send_text(text), 5)
            except Exception:
                pass  # that phone's own loop notices the lost connection

        await asyncio.gather(*(one(ws) for uid, (ws, _) in list(self.people.items()) if uid != skip))


live: dict[str, Live] = {}


def public_room(r: dict) -> dict:
    here = live.get(r["_id"])
    state = (here and here.state) or {}
    return {
        "id": r["_id"], "name": r["name"], "code": r["code"], "is_public": r["is_public"],
        "host_id": r["host_id"], "host_name": r["host_name"], "tags": r["tags"],
        "created_at": r["created"].isoformat(), "listener_count": len(here.people) if here else 0,
        **{k: state[k] for k in ("current_song_id", "current_song_title", "current_song_artist",
                                 "current_song_thumbnail", "is_playing") if k in state},
    }


async def end_room(room_id: str) -> None:
    here = live.pop(room_id, None)
    await db.rooms.delete_one({"_id": room_id})
    await db.messages.delete_many({"room_id": room_id})
    if here:
        await here.send({"type": "ended"})
        for ws, _ in list(here.people.values()):
            try:
                await ws.close(4004)
            except Exception:
                pass


async def sweep_rooms() -> None:
    """Ends rooms whose host has been gone too long, so nobody joins an empty room."""
    while True:
        await asyncio.sleep(min(15, HOST_GRACE_SECONDS))
        try:
            t = time.monotonic()
            for rid, here in list(live.items()):
                if here.host_id not in here.people and t - here.host_left > HOST_GRACE_SECONDS:
                    await end_room(rid)
            old = now() - timedelta(seconds=HOST_GRACE_SECONDS)
            async for r in db.rooms.find({"created": {"$lt": old}}, {"_id": 1, "host_id": 1}):
                live.setdefault(r["_id"], Live(r["host_id"]))  # left over from a restart: start its grace time
        except Exception as e:
            log.warning("room sweep: %s", e)


@app.get("/rooms")
async def public_rooms(_: dict = Depends(current_user)):
    ids = [rid for rid, h in live.items() if h.host_id in h.people]
    rows = [public_room(r) async for r in db.rooms.find({"_id": {"$in": ids}, "is_public": True}).limit(100)]
    return sorted(rows, key=lambda r: -r["listener_count"])


@app.get("/rooms/mine")
async def my_rooms(user: dict = Depends(current_user)):
    return [public_room(r) async for r in db.rooms.find({"host_id": user["_id"]}).sort("created", -1)]


@app.get("/rooms/code/{code}")
async def room_by_code(code: str, user: dict = Depends(current_user)):
    limit(f"join:{user['_id']}", 20, 300)
    room = await db.rooms.find_one({"code": code.strip()})
    if not room:
        raise HTTPException(404, "No live room has this code")
    return public_room(room)


@app.post("/rooms")
async def create_room(body: NewRoom, user: dict = Depends(current_user)):
    limit(f"room:{user['_id']}", 10, 600)
    for old in [r["_id"] async for r in db.rooms.find({"host_id": user["_id"]}, {"_id": 1})]:
        await end_room(old)  # one live room per host
    room = {
        "_id": secrets.token_hex(8), "name": body.name.strip() or f"{user['display_name']}'s room",
        "is_public": body.is_public, "tags": [t[:20] for t in body.tags],
        "host_id": user["_id"], "host_name": user["display_name"], "created": now(),
    }
    for _ in range(30):
        room["code"] = f"{secrets.randbelow(9000) + 1000}"
        try:
            await db.rooms.insert_one(room)
            break
        except DuplicateKeyError:
            continue
    else:
        raise HTTPException(503, "All rooms are full right now. Please try again.")
    live[room["_id"]] = Live(user["_id"])
    return public_room(room)


@app.delete("/rooms/{room_id}")
async def delete_room(room_id: str, user: dict = Depends(current_user)):
    room = await db.rooms.find_one({"_id": room_id})
    if room and room["host_id"] != user["_id"]:
        raise HTTPException(403, "Only the host can end this room")
    if room:
        await end_room(room_id)
    return {"ok": True}


def clean_song(m: dict) -> dict | None:
    if not isinstance(m, dict) or not m.get("id"):
        return None
    return {"id": str(m["id"])[:200], "title": str(m.get("title", ""))[:300], "artist": str(m.get("artist", ""))[:300],
            "thumbnail": str(m.get("thumbnail", ""))[:1000], "media": str(m.get("media", ""))[:1000]}


def clean_state(m: dict) -> dict:
    """What the host is playing. "at" is the server time at which that position was true."""
    t = now_ms()
    at = int(m.get("at") or t)
    return {
        "type": "state",
        "current_song_id": str(m.get("current_song_id", ""))[:200],
        "current_song_title": str(m.get("current_song_title", ""))[:300],
        "current_song_artist": str(m.get("current_song_artist", ""))[:300],
        "current_song_thumbnail": str(m.get("current_song_thumbnail", ""))[:1000],
        "current_song_media": str(m.get("current_song_media", ""))[:1000],
        "next_song": clean_song(m.get("next_song")),
        "is_playing": bool(m.get("is_playing")),
        "playback_position_ms": max(0, int(m.get("playback_position_ms") or 0)),
        "at": at if abs(at - t) < 3000 else t,
    }


@app.websocket("/rooms/{room_id}/live")
async def room_live(ws: WebSocket, room_id: str):
    user = await user_from_token(ws.headers.get("authorization"))
    room = await db.rooms.find_one({"_id": room_id}) if user else None
    await ws.accept()
    if not user or not room:
        await ws.close(4001 if not user else 4004)
        return
    uid = user["_id"]
    here = live.setdefault(room_id, Live(room["host_id"]))
    is_host = uid == here.host_id
    replaced = here.people.get(uid)
    here.people[uid] = (ws, user)
    if replaced:
        try:
            await replaced[0].close(4009)  # the same account joined again
        except Exception:
            pass
    try:
        past = [m async for m in db.messages.find({"room_id": room_id}).sort("at", -1).limit(100)]
        await ws.send_text(json.dumps({
            "type": "hello", "now": now_ms(), "you": uid, "is_host": is_host, "room": public_room(room),
            "people": here.listing(), "state": here.state, "messages": [public_message(m) for m in reversed(past)],
        }))
        await here.send({"type": "people", "people": here.listing()}, skip=uid)
        chats: deque = deque(maxlen=10)
        while True:
            raw = await ws.receive_text()
            if len(raw) > 16_000:
                continue
            try:
                m = json.loads(raw)
                kind = m.get("type")
                if kind == "ping":
                    await ws.send_text(json.dumps({"type": "pong", "t": m.get("t"), "now": now_ms()}))
                elif kind == "state" and is_host:
                    here.state = clean_state(m)
                    await here.send(here.state, skip=uid)
                elif kind == "chat":
                    text = str(m.get("text", "")).strip()[:4000]
                    t = time.monotonic()
                    if not text or (len(chats) == 10 and t - chats[0] < 10):
                        continue
                    chats.append(t)
                    row = {"_id": secrets.token_hex(12), "room_id": room_id, "sender_id": uid,
                           "sender_name": user["display_name"], "avatar_url": user.get("photo_url", ""),
                           "text": text, "at": now(), "client_id": str(m.get("client_id", ""))[:60]}
                    await db.messages.insert_one(row)
                    await here.send({"type": "chat", "message": public_message(row)})
            except (ValueError, TypeError, AttributeError):
                continue
    except (WebSocketDisconnect, RuntimeError):
        pass
    finally:
        if here.people.get(uid, (None,))[0] is ws:
            del here.people[uid]
            if is_host:
                here.host_left = time.monotonic()
            await here.send({"type": "people", "people": here.listing()})


def public_message(m: dict) -> dict:
    return {"id": m["_id"], "room_id": m["room_id"], "sender_id": m["sender_id"], "sender_name": m["sender_name"],
            "avatar_url": m["avatar_url"], "text": m["text"], "created_at": m["at"].isoformat(),
            "client_id": m.get("client_id", "")}
