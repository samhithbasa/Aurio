"""Run:  MONGODB_URI=mongodb://127.0.0.1:27099 python -m pytest -q
Uses its own throw-away database and never sends a real email."""
import os
import re
import secrets
import time

import pytest

os.environ["MONGODB_DB"] = "aurio_test_" + secrets.token_hex(4)
os.environ.setdefault("MONGODB_URI", "mongodb://127.0.0.1:27099")
os.environ["HOST_GRACE_SECONDS"] = "1"
os.environ["GOOGLE_WEB_CLIENT_ID"] = "test-client"

from fastapi.testclient import TestClient  # noqa: E402
from pymongo import MongoClient  # noqa: E402

import app as server  # noqa: E402
import mailer  # noqa: E402

sent = []


@pytest.fixture(scope="session")
def client():
    async def fake_send(to, subject, body, code=""):
        sent.append((to, subject, code))
    mailer.send = fake_send
    with TestClient(server.app) as c:
        yield c
    MongoClient(os.environ["MONGODB_URI"]).drop_database(os.environ["MONGODB_DB"])


def code_for(email):
    return [c for to, _, c in sent if to == email and c][-1]


def signup(c, name=None):
    email = f"{name or secrets.token_hex(5)}@example.com"
    assert c.post("/auth/code", json={"email": email}).status_code == 200
    r = c.post("/auth/register", json={"email": email, "code": code_for(email), "password": "correct horse"})
    assert r.status_code == 200, r.text
    return email, r.json()["user"], {"Authorization": "Bearer " + r.json()["token"]}


def test_signup_login_and_code_never_leaks(client):
    email, user, auth = signup(client)
    assert client.get("/me", headers=auth).json()["email"] == email
    r = client.post("/auth/code", json={"email": "leak@example.com"})
    assert not re.search(r"\d{6}", r.text)
    assert client.post("/auth/login", json={"email": email.upper(), "password": "correct horse"}).status_code == 200
    assert client.post("/auth/login", json={"email": email, "password": "wrong"}).status_code == 401
    assert client.post("/auth/code", json={"email": email}).status_code == 409
    raw = MongoClient(os.environ["MONGODB_URI"])[os.environ["MONGODB_DB"]].users.find_one({"email": email})
    assert "correct horse" not in str(raw)


def test_code_stops_after_five_guesses(client):
    email = "guess@example.com"
    client.post("/auth/code", json={"email": email})
    good = code_for(email)
    bad = "000000" if good != "000000" else "111111"
    for _ in range(5):
        assert client.post("/auth/register", json={"email": email, "code": bad, "password": "12345678"}).status_code == 400
    assert client.post("/auth/register", json={"email": email, "code": good, "password": "12345678"}).status_code == 400


def test_reset_signs_out_old_phones(client):
    email, _, old = signup(client)
    assert client.post("/auth/code", json={"email": "nobody@example.com", "purpose": "reset"}).status_code == 200
    client.post("/auth/code", json={"email": email, "purpose": "reset"})
    r = client.post("/auth/reset", json={"email": email, "code": code_for(email), "password": "new password"})
    assert r.status_code == 200
    assert client.get("/me", headers=old).status_code == 401
    assert client.post("/auth/login", json={"email": email, "password": "correct horse"}).status_code == 401
    assert client.post("/auth/login", json={"email": email, "password": "new password"}).status_code == 200


def test_mail_failure_is_reported(client, monkeypatch):
    async def broken(*_):
        raise mailer.MailError("down")
    monkeypatch.setattr(mailer, "send_code", broken)
    r = client.post("/auth/code", json={"email": "down@example.com"})
    assert r.status_code == 503 and "could not send" in r.text


def test_fake_google_token_and_no_token(client):
    assert client.post("/auth/google", json={"id_token": "a.b.c"}).status_code == 401
    assert client.get("/rooms").status_code == 401


def until(ws, kind):
    for _ in range(20):
        m = ws.receive_json()
        if m["type"] == kind:
            return m
    raise AssertionError(kind)


def test_room_from_start_to_end(client):
    _, host, ha = signup(client)
    _, guest, ga = signup(client)
    room = client.post("/rooms", json={"name": "Night", "is_public": True}, headers=ha).json()
    assert client.get("/rooms", headers=ga).json() == []  # not shown until the host is really there
    assert client.delete(f"/rooms/{room['id']}", headers=ga).status_code == 403
    url = f"/rooms/{room['id']}/live"
    with client.websocket_connect(url, headers=ha) as h:
        assert h.receive_json()["is_host"] is True
        found = client.get(f"/rooms/code/{room['code']}", headers=ga).json()
        assert found["id"] == room["id"]
        with client.websocket_connect(url, headers=ga) as g:
            assert g.receive_json()["is_host"] is False
            assert len(until(h, "people")["people"]) == 2
            assert client.get("/rooms", headers=ga).json()[0]["listener_count"] == 2
            h.send_json({"type": "state", "current_song_id": "s1", "is_playing": True, "playback_position_ms": 5000,
                         "at": server.now_ms() - 50})
            s = until(g, "state")
            assert s["current_song_id"] == "s1" and abs(server.now_ms() - s["at"]) < 2000
            g.send_json({"type": "state", "current_song_id": "hijack"})  # a guest cannot control the room
            g.send_json({"type": "chat", "text": "hello ] [x]", "client_id": "c1"})
            assert until(h, "chat")["message"]["text"] == "hello ] [x]"
            assert until(g, "chat")["message"]["client_id"] == "c1"
            assert server.live[room["id"]].state["current_song_id"] == "s1"
            g.send_text("not json")
            g.send_json({"type": "ping", "t": 7})
            assert until(g, "pong")["t"] == 7
            assert client.delete(f"/rooms/{room['id']}", headers=ha).status_code == 200
            until(g, "ended")
    assert client.get(f"/rooms/code/{room['code']}", headers=ga).status_code == 404


def test_room_ends_when_host_disappears(client):
    _, _, ha = signup(client)
    room = client.post("/rooms", json={}, headers=ha).json()
    with client.websocket_connect(f"/rooms/{room['id']}/live", headers=ha) as h:
        h.receive_json()
        time.sleep(2.5)
        assert client.get(f"/rooms/code/{room['code']}", headers=ha).status_code == 200
    time.sleep(3)
    assert client.get(f"/rooms/code/{room['code']}", headers=ha).status_code == 404
