import json
import os
import socket
import sys
import threading
import time
import urllib.error
import urllib.request
import uuid

import pytest
import uvicorn

SERVER_DIR = os.path.abspath(os.path.join(os.path.dirname(__file__), ".."))
if SERVER_DIR not in sys.path:
    sys.path.insert(0, SERVER_DIR)

from app import admin as admin_cli  # noqa: E402
from app import auth, db, push_service  # noqa: E402
from app.main import app  # noqa: E402


class RecordingPushSender:
    def __init__(self):
        self.calls = []

    def send_vault_changed(self, vault_id: str, owner_id: str = "") -> int:
        self.calls.append((vault_id, owner_id))
        return 1


def _find_free_port() -> int:
    with socket.socket(socket.AF_INET, socket.SOCK_STREAM) as s:
        s.bind(("127.0.0.1", 0))
        return s.getsockname()[1]


def _api_request(base_url: str, method: str, path: str, body=None, token=None, vault_id=None):
    headers = {}
    if token is not None:
        headers["Authorization"] = f"Bearer {token}"
    if vault_id is not None:
        headers["X-Vault-Id"] = vault_id
    if body is not None:
        headers["Content-Type"] = "application/json"
        data = json.dumps(body).encode("utf-8")
    else:
        data = None

    req = urllib.request.Request(f"{base_url}{path}", data=data, headers=headers, method=method)
    try:
        with urllib.request.urlopen(req, timeout=15) as resp:
            content = resp.read()
            ctype = resp.headers.get("Content-Type", "")
            if "application/json" in ctype:
                return resp.status, json.loads(content.decode("utf-8"))
            return resp.status, content
    except urllib.error.HTTPError as e:
        content = e.read()
        try:
            return e.code, json.loads(content.decode("utf-8"))
        except Exception:
            return e.code, content


def _make_note(note_id: str, title: str, content: str, ts: int = 1000) -> dict:
    return {
        "id": note_id,
        "folder_id": None,
        "encrypted_title": title,
        "encrypted_content": content,
        "created_at": ts,
        "updated_at": ts,
        "deleted": False,
        "version": 1,
    }


@pytest.fixture()
def live_server(tmp_path, monkeypatch):
    """Start an isolated uvicorn instance with a temp allowlist and recording push sender."""
    token = f"push-test-token-{uuid.uuid4().hex}"
    allowlist_file = tmp_path / "allowed_vaults.txt"

    monkeypatch.setenv("KAPSULA_SERVER_TOKEN", token)
    monkeypatch.setenv("KAPSULA_ALLOWED_VAULTS", "")
    monkeypatch.setenv("KAPSULA_ALLOWED_VAULTS_FILE", str(allowlist_file))
    monkeypatch.setenv("KAPSULA_AUTO_CAPTURE", "true")
    monkeypatch.setenv("KAPSULA_MAX_VAULTS", "5")
    monkeypatch.setenv("KAPSULA_ALLOWED_VAULTS_CACHE_TTL_SECONDS", "0")
    monkeypatch.setenv("KAPSULA_DEV_MODE", "1")

    auth.reset_allowlist_cache()
    auth.reset_rate_limits()
    db.init_db()

    fake_sender = RecordingPushSender()
    push_service.set_push_sender_for_tests(fake_sender)

    port = _find_free_port()
    base_url = f"http://127.0.0.1:{port}"
    cfg = uvicorn.Config(app, host="127.0.0.1", port=port, log_level="warning")
    server = uvicorn.Server(cfg)
    thread = threading.Thread(target=server.run, daemon=True)
    thread.start()

    deadline = time.time() + 10
    while time.time() < deadline:
        try:
            st, _ = _api_request(base_url, "GET", "/health")
            if st == 200:
                break
        except Exception:
            time.sleep(0.05)

    try:
        yield {
            "base_url": base_url,
            "token": token,
            "sender": fake_sender,
        }
    finally:
        server.should_exit = True
        thread.join(timeout=5)
        push_service.set_push_sender_for_tests(None)
        auth.reset_allowlist_cache()
        auth.reset_rate_limits()


def test_v1_push_register_sync_notify_and_unregister(live_server):
    base_url = live_server["base_url"]
    token = live_server["token"]
    sender = live_server["sender"]

    vault_id = f"fcmv1-{uuid.uuid4().hex}"
    fcm_token = f"fcm-token-{uuid.uuid4().hex}"

    # Invalid / blank tokens are rejected
    st, _ = _api_request(
        base_url, "POST", "/api/v1/push/register", token=token, vault_id=vault_id, body={"token": "   "}
    )
    assert st == 400
    st, _ = _api_request(
        base_url, "POST", "/api/v1/push/register", token=token, vault_id=vault_id, body={"token": ""}
    )
    assert st == 422

    # Register FCM token for vault (idempotent upsert)
    st, reg = _api_request(
        base_url, "POST", "/api/v1/push/register", token=token, vault_id=vault_id, body={"token": fcm_token}
    )
    assert st == 200
    assert reg == {"status": "ok"}

    st, reg_dup = _api_request(
        base_url, "POST", "/api/v1/push/register", token=token, vault_id=vault_id, body={"token": fcm_token}
    )
    assert st == 200
    assert reg_dup == {"status": "ok"}

    with db.get_conn() as conn:
        assert db.list_push_tokens(conn, "", vault_id) == [fcm_token]

    # Empty push should not trigger notification
    st, _ = _api_request(
        base_url, "POST", "/api/v1/sync/push", token=token, vault_id=vault_id, body={}
    )
    assert st == 200
    assert sender.calls == []

    # Push with a new note triggers notification for (vault_id, "")
    st, push = _api_request(
        base_url,
        "POST",
        "/api/v1/sync/push",
        token=token,
        vault_id=vault_id,
        body={"notes": [_make_note(str(uuid.uuid4()), "enc-t", "enc-c")]},
    )
    assert st == 200
    assert len(push["applied_notes"]) == 1
    assert sender.calls == [(vault_id, "")]

    # Unregister token -> no further notifications
    st, unreg = _api_request(
        base_url, "POST", "/api/v1/push/unregister", token=token, vault_id=vault_id, body={"token": fcm_token}
    )
    assert st == 200
    assert unreg == {"status": "ok"}

    with db.get_conn() as conn:
        assert db.list_push_tokens(conn, "", vault_id) == []

    sender.calls.clear()
    st, push2 = _api_request(
        base_url,
        "POST",
        "/api/v1/sync/push",
        token=token,
        vault_id=vault_id,
        body={"notes": [_make_note(str(uuid.uuid4()), "enc-t2", "enc-c2")]},
    )
    assert st == 200
    assert len(push2["applied_notes"]) == 1
    assert sender.calls == []


def test_v2_push_register_sync_notify_and_unregister(live_server):
    base_url = live_server["base_url"]
    sender = live_server["sender"]

    email = f"fcm-v2-{uuid.uuid4().hex[:12]}@example.com"
    password = "password123"
    assert admin_cli.main(["create-user", email, password]) == 0

    st, login_resp = _api_request(
        base_url,
        "POST",
        "/api/v2/auth/login",
        body={"email": email, "password": password, "device_name": "PushPhone"},
    )
    assert st == 200, login_resp
    user_token = login_resp["token"]
    owner_id = login_resp["user_id"]
    vault_id = f"fcmv2-{uuid.uuid4().hex}"
    fcm_token = f"v2-fcm-token-{uuid.uuid4().hex}"

    # Register token for v2 user & vault
    st, reg = _api_request(
        base_url,
        "POST",
        "/api/v2/push/register",
        token=user_token,
        vault_id=vault_id,
        body={"token": fcm_token},
    )
    assert st == 200
    assert reg == {"status": "ok"}

    with db.get_conn() as conn:
        assert db.list_push_tokens(conn, owner_id, vault_id) == [fcm_token]

    # Sync push triggers notification for (vault_id, owner_id)
    st, push = _api_request(
        base_url,
        "POST",
        "/api/v2/sync/push",
        token=user_token,
        vault_id=vault_id,
        body={"notes": [_make_note(str(uuid.uuid4()), "enc-v2-t", "enc-v2-c")]},
    )
    assert st == 200
    assert len(push["applied_notes"]) == 1
    assert sender.calls == [(vault_id, owner_id)]

    # Unregister removes token and stops further notifications
    st, unreg = _api_request(
        base_url,
        "POST",
        "/api/v2/push/unregister",
        token=user_token,
        vault_id=vault_id,
        body={"token": fcm_token},
    )
    assert st == 200
    assert unreg == {"status": "ok"}

    sender.calls.clear()
    st, _ = _api_request(
        base_url,
        "POST",
        "/api/v2/sync/push",
        token=user_token,
        vault_id=vault_id,
        body={"notes": [_make_note(str(uuid.uuid4()), "enc-v2-t2", "enc-v2-c2")]},
    )
    assert st == 200
    assert sender.calls == []


def test_noop_sender_when_unconfigured(monkeypatch):
    push_service.set_push_sender_for_tests(None)
    monkeypatch.setenv("KAPSULA_FCM_SERVICE_ACCOUNT_FILE", "")
    monkeypatch.delenv("KAPSULA_FCM_ENABLED", raising=False)

    sender = push_service.get_push_sender()
    assert isinstance(sender, push_service.NoopPushSender)
    assert sender.send_vault_changed("some-vault-id-123456", "") == 0
