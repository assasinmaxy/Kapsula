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
from fastapi import HTTPException

SERVER_DIR = os.path.abspath(os.path.join(os.path.dirname(__file__), ".."))
if SERVER_DIR not in sys.path:
    sys.path.insert(0, SERVER_DIR)

from app import auth, db  # noqa: E402
from app.main import app  # noqa: E402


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


def _make_note(note_id: str, folder_id: str, title: str, content: str, ts: int = 1000) -> dict:
    return {
        "id": note_id,
        "folder_id": folder_id,
        "encrypted_title": title,
        "encrypted_content": content,
        "created_at": ts,
        "updated_at": ts,
        "deleted": False,
        "version": 1,
    }


def _make_folder(folder_id: str, name: str, ts: int = 1000) -> dict:
    return {
        "id": folder_id,
        "parent_id": None,
        "encrypted_name": name,
        "depth": 0,
        "created_at": ts,
        "updated_at": ts,
        "deleted": False,
        "version": 1,
    }


@pytest.fixture()
def live_server(tmp_path, monkeypatch):
    """Start an isolated uvicorn instance with a temp allowed_vaults.txt file."""
    token = f"test-token-{uuid.uuid4().hex}"
    allowlist_file = tmp_path / "allowed_vaults.txt"

    monkeypatch.setenv("KAPSULA_SERVER_TOKEN", token)
    monkeypatch.setenv("KAPSULA_ALLOWED_VAULTS", "")
    monkeypatch.setenv("KAPSULA_ALLOWED_VAULTS_FILE", str(allowlist_file))
    monkeypatch.setenv("KAPSULA_AUTO_CAPTURE", "true")
    monkeypatch.setenv("KAPSULA_MAX_VAULTS", "3")
    monkeypatch.setenv("KAPSULA_ALLOWED_VAULTS_CACHE_TTL_SECONDS", "0")
    monkeypatch.setenv("KAPSULA_SYNC_RATE_LIMIT_WINDOW_SECONDS", "60")
    monkeypatch.setenv("KAPSULA_SYNC_RATE_LIMIT_PER_VAULT", "120")
    monkeypatch.setenv("KAPSULA_SYNC_RATE_LIMIT_PER_IP", "300")

    auth.reset_allowlist_cache()
    auth.reset_rate_limits()
    db.init_db()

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
            "allowlist_file": allowlist_file,
        }
    finally:
        server.should_exit = True
        thread.join(timeout=5)
        auth.reset_allowlist_cache()
        auth.reset_rate_limits()


def test_self_hosted_allowlist_auto_capture_two_devices_and_limits(live_server, caplog, monkeypatch):
    base_url = live_server["base_url"]
    token = live_server["token"]
    allowlist_file = live_server["allowlist_file"]

    vault1 = f"device1-{uuid.uuid4().hex}"
    vault2 = f"device2-{uuid.uuid4().hex}"
    vault3 = f"device3-{uuid.uuid4().hex}"

    # 1. Server starts with valid token, empty allowlist, auto-capture=true, max_vaults=3.
    assert not allowlist_file.exists()

    # 2. Device 1 connects with token -> accepted and auto-captured into allowed_vaults.txt.
    st, pull1_empty = _api_request(base_url, "GET", "/api/v1/sync?since=0", token=token, vault_id=vault1)
    assert st == 200, f"Expected Device 1 auto-capture 200, got {st}: {pull1_empty}"
    assert allowlist_file.exists()
    captured_text = allowlist_file.read_text(encoding="utf-8")
    assert vault1 in captured_text
    assert "auto-captured" in captured_text

    # 3. Device 1 creates 2 non-empty notes, pushes them, pulls back and verifies both intact.
    d1_folder = str(uuid.uuid4())
    d1_note_a = str(uuid.uuid4())
    d1_note_b = str(uuid.uuid4())
    st, push1 = _api_request(
        base_url,
        "POST",
        "/api/v1/sync/push",
        token=token,
        vault_id=vault1,
        body={
            "folders": [_make_folder(d1_folder, "enc-d1-folder")],
            "notes": [
                _make_note(d1_note_a, d1_folder, "enc-d1-title-1", "enc-d1-content-1"),
                _make_note(d1_note_b, d1_folder, "enc-d1-title-2", "enc-d1-content-2"),
            ],
        },
    )
    assert st == 200, f"Device 1 push failed: {st} {push1}"
    assert len(push1["applied_notes"]) == 2

    st, pull1 = _api_request(base_url, "GET", "/api/v1/sync?since=0", token=token, vault_id=vault1)
    assert st == 200
    d1_notes = {n["id"]: n for n in pull1["notes"]}
    assert set(d1_notes.keys()) == {d1_note_a, d1_note_b}
    assert d1_notes[d1_note_a]["encrypted_title"] == "enc-d1-title-1"
    assert d1_notes[d1_note_a]["encrypted_content"] == "enc-d1-content-1"
    assert d1_notes[d1_note_b]["encrypted_title"] == "enc-d1-title-2"
    assert d1_notes[d1_note_b]["encrypted_content"] == "enc-d1-content-2"

    # 4. Device 2 (new vault-id) connects with same token -> rejected 403, NOT auto-captured.
    with caplog.at_level("WARNING", logger="kapsula.auth"):
        st, err2 = _api_request(base_url, "GET", "/api/v1/sync?since=0", token=token, vault_id=vault2)
    assert st == 403
    assert err2["detail"]["code"] == "vault_not_allowed"
    assert vault2 in err2["detail"]["vault_id"]
    assert vault2 not in allowlist_file.read_text(encoding="utf-8")
    assert any(vault2 in rec.message for rec in caplog.records)

    # 5. Admin manually appends vault-id 2 (with comment & blank lines) without restarting server.
    existing = allowlist_file.read_text(encoding="utf-8")
    allowlist_file.write_text(
        f"# Admin comment line\n\n{existing.rstrip()}\n{vault2} # second device\n",
        encoding="utf-8",
    )

    # 6. Device 2 syncs, creates 2 non-empty notes, pushes them, pulls back and verifies both intact.
    st, pull2_empty = _api_request(base_url, "GET", "/api/v1/sync?since=0", token=token, vault_id=vault2)
    assert st == 200, f"Expected Device 2 allowed 200, got {st}: {pull2_empty}"
    assert pull2_empty["notes"] == []

    d2_folder = str(uuid.uuid4())
    d2_note_a = str(uuid.uuid4())
    d2_note_b = str(uuid.uuid4())
    st, push2 = _api_request(
        base_url,
        "POST",
        "/api/v1/sync/push",
        token=token,
        vault_id=vault2,
        body={
            "folders": [_make_folder(d2_folder, "enc-d2-folder")],
            "notes": [
                _make_note(d2_note_a, d2_folder, "enc-d2-title-1", "enc-d2-content-1"),
                _make_note(d2_note_b, d2_folder, "enc-d2-title-2", "enc-d2-content-2"),
            ],
        },
    )
    assert st == 200
    assert len(push2["applied_notes"]) == 2

    st, pull2 = _api_request(base_url, "GET", "/api/v1/sync?since=0", token=token, vault_id=vault2)
    assert st == 200
    d2_notes = {n["id"]: n for n in pull2["notes"]}
    assert set(d2_notes.keys()) == {d2_note_a, d2_note_b}
    assert d2_notes[d2_note_a]["encrypted_content"] == "enc-d2-content-1"
    assert d2_notes[d2_note_b]["encrypted_content"] == "enc-d2-content-2"

    # 7. Re-check Device 1: still syncs, sees its own 2 notes intact, unaffected by Device 2.
    st, pull1_again = _api_request(base_url, "GET", "/api/v1/sync?since=0", token=token, vault_id=vault1)
    assert st == 200
    d1_notes_again = {n["id"]: n for n in pull1_again["notes"]}
    assert set(d1_notes_again.keys()) == {d1_note_a, d1_note_b}
    assert d1_notes_again[d1_note_a]["encrypted_title"] == "enc-d1-title-1"
    assert d1_notes_again[d1_note_a]["encrypted_content"] == "enc-d1-content-1"
    assert d1_notes_again[d1_note_b]["encrypted_title"] == "enc-d1-title-2"
    assert d1_notes_again[d1_note_b]["encrypted_content"] == "enc-d1-content-2"

    # Verify unknown third vault is also rejected.
    st, err3 = _api_request(base_url, "GET", "/api/v1/sync?since=0", token=token, vault_id=vault3)
    assert st == 403
    assert err3["detail"]["code"] == "vault_not_allowed"

    # 8. Removing vault-id 2 blocks Device 2 (403) WITHOUT deleting its stored notes.
    allowlist_file.write_text(f"{vault1} # auto-captured\n", encoding="utf-8")
    st, blocked2 = _api_request(base_url, "GET", "/api/v1/sync?since=0", token=token, vault_id=vault2)
    assert st == 403
    assert blocked2["detail"]["code"] == "vault_not_allowed"

    # Re-add vault-id 2 -> previously pushed notes must still be intact in DB.
    allowlist_file.write_text(f"{vault1}\n{vault2} # re-added\n", encoding="utf-8")
    st, pull2_restored = _api_request(base_url, "GET", "/api/v1/sync?since=0", token=token, vault_id=vault2)
    assert st == 200
    assert {n["id"] for n in pull2_restored["notes"]} == {d2_note_a, d2_note_b}

    # 9. Rate limiting returns 429 when threshold is exceeded.
    auth.reset_rate_limits()
    monkeypatch.setenv("KAPSULA_SYNC_RATE_LIMIT_WINDOW_SECONDS", "60")
    monkeypatch.setenv("KAPSULA_SYNC_RATE_LIMIT_PER_VAULT", "3")
    monkeypatch.setenv("KAPSULA_SYNC_RATE_LIMIT_PER_IP", "100")

    for i in range(3):
        st, _ = _api_request(base_url, "GET", "/api/v1/sync?since=0", token=token, vault_id=vault1)
        assert st == 200, f"Request {i + 1} should succeed before limit"

    st, rl_err = _api_request(base_url, "GET", "/api/v1/sync?since=0", token=token, vault_id=vault1)
    assert st == 429
    assert rl_err["detail"]["code"] == "rate_limit_exceeded"


def test_zero_max_vaults_rejects_initial_auto_capture(tmp_path, monkeypatch):
    allowlist_file = tmp_path / "allowed_vaults.txt"
    vault_id = f"device-{uuid.uuid4().hex}"
    monkeypatch.setenv("KAPSULA_ALLOWED_VAULTS", "")
    monkeypatch.setenv("KAPSULA_ALLOWED_VAULTS_FILE", str(allowlist_file))
    monkeypatch.setenv("KAPSULA_AUTO_CAPTURE", "true")
    monkeypatch.setenv("KAPSULA_MAX_VAULTS", "0")
    auth.reset_allowlist_cache()

    try:
        with pytest.raises(HTTPException) as exc_info:
            auth.enforce_vault_allowlist(vault_id)

        assert exc_info.value.status_code == 403
        assert exc_info.value.detail["code"] == "vault_not_allowed"
        assert not allowlist_file.exists()
    finally:
        auth.reset_allowlist_cache()
