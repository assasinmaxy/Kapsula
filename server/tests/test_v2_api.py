import json
import logging
import os
import re
import socket
import sys
import threading
import time
import unittest
import urllib.error
import urllib.request
import uuid

import uvicorn

SERVER_DIR = os.path.abspath(os.path.join(os.path.dirname(__file__), ".."))
if SERVER_DIR not in sys.path:
    sys.path.insert(0, SERVER_DIR)

from app import admin as admin_cli  # noqa: E402
from app import db  # noqa: E402
from app.main import app  # noqa: E402


class _CodeLogHandler(logging.Handler):
    def __init__(self):
        super().__init__()
        self.codes = {}

    def emit(self, record):
        msg = self.format(record)
        m = re.search(r"Email code for (\S+) \((\w+)\): (\d{6})", msg)
        if m:
            self.codes[(m.group(1), m.group(2))] = m.group(3)


def _find_free_port() -> int:
    with socket.socket(socket.AF_INET, socket.SOCK_STREAM) as s:
        s.bind(("127.0.0.1", 0))
        return s.getsockname()[1]


def api_request(base_url: str, method: str, path: str, body=None, token=None, vault_id=None, raw_bytes=None):
    headers = {}
    if token is not None:
        headers["Authorization"] = f"Bearer {token}"
    if vault_id is not None:
        headers["X-Vault-Id"] = vault_id
    if raw_bytes is not None:
        headers["Content-Type"] = "application/octet-stream"
        data = raw_bytes
    elif body is not None:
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


class KapsulaV2ApiTest(unittest.TestCase):
    _server = None
    _thread = None
    _log_handler = None
    base_url = ""

    @classmethod
    def setUpClass(cls):
        os.environ.setdefault("KAPSULA_DEV_MODE", "1")
        cls._log_handler = _CodeLogHandler()
        logging.getLogger("kapsula.email").addHandler(cls._log_handler)

        ext_url = os.environ.get("KAPSULA_TEST_URL", "").strip()
        if ext_url:
            cls.base_url = ext_url.rstrip("/")
        else:
            db.init_db()
            port = _find_free_port()
            cls.base_url = f"http://127.0.0.1:{port}"
            cfg = uvicorn.Config(app, host="127.0.0.1", port=port, log_level="warning")
            cls._server = uvicorn.Server(cfg)
            cls._thread = threading.Thread(target=cls._server.run, daemon=True)
            cls._thread.start()
            deadline = time.time() + 10
            while time.time() < deadline:
                try:
                    st, _ = api_request(cls.base_url, "GET", "/health")
                    if st == 200:
                        break
                except Exception:
                    time.sleep(0.05)

    @classmethod
    def tearDownClass(cls):
        if cls._server is not None:
            cls._server.should_exit = True
        if cls._thread is not None:
            cls._thread.join(timeout=5)
        if cls._log_handler is not None:
            logging.getLogger("kapsula.email").removeHandler(cls._log_handler)

    def _req(self, method: str, path: str, body=None, token=None, vault_id=None, raw_bytes=None):
        return api_request(self.base_url, method, path, body=body, token=token, vault_id=vault_id, raw_bytes=raw_bytes)

    def _create_verified_user_and_login(self, password="password123", device_name="TestPhone"):
        email = f"user-{uuid.uuid4().hex[:12]}@example.com"
        rc = admin_cli.main(["create-user", email, password])
        self.assertEqual(rc, 0)
        st, login_resp = self._req(
            "POST",
            "/api/v2/auth/login",
            body={"email": email, "password": password, "device_name": device_name},
        )
        self.assertEqual(st, 200, login_resp)
        return email, login_resp

    def test_register_verify_login_logout_and_password_reset(self):
        email = f"reg-{uuid.uuid4().hex[:12]}@example.com"

        # Short password rejected
        st, _ = self._req("POST", "/api/v2/auth/register", body={"email": email, "password": "short"})
        self.assertEqual(st, 400)

        # Register
        st, resp = self._req("POST", "/api/v2/auth/register", body={"email": email, "password": "strongpassword1"})
        self.assertEqual(st, 201, resp)
        self.assertEqual(resp["status"], "verification_required")

        # Login before verification -> 403
        st, err = self._req("POST", "/api/v2/auth/login", body={"email": email, "password": "strongpassword1"})
        self.assertEqual(st, 403)
        self.assertEqual(err["detail"]["code"], "email_not_verified")

        # Resend within 60s -> 429
        st, err = self._req("POST", "/api/v2/auth/resend-code", body={"email": email})
        self.assertEqual(st, 429)

        code = self._log_handler.codes.get((email, "verify_email"))
        self.assertIsNotNone(code, "Dev mode code must be logged")

        # Wrong code -> 400
        st, _ = self._req("POST", "/api/v2/auth/verify-email", body={"email": email, "code": "000000" if code != "000000" else "111111"})
        self.assertEqual(st, 400)

        # Correct code -> 200
        st, resp = self._req("POST", "/api/v2/auth/verify-email", body={"email": email, "code": code})
        self.assertEqual(st, 200)
        self.assertEqual(resp["status"], "verified")

        # Login -> 200
        st, login_resp = self._req("POST", "/api/v2/auth/login", body={"email": email, "password": "strongpassword1", "device_name": "Pixel"})
        self.assertEqual(st, 200)
        token = login_resp["token"]
        self.assertEqual(len(token), 64)  # 256-bit hex

        # Password reset
        st, _ = self._req("POST", "/api/v2/auth/password-reset/request", body={"email": email})
        self.assertEqual(st, 200)
        reset_code = self._log_handler.codes.get((email, "reset_password"))
        self.assertIsNotNone(reset_code)

        st, _ = self._req(
            "POST",
            "/api/v2/auth/password-reset/confirm",
            body={"email": email, "code": reset_code, "new_password": "newstrongpassword2"},
        )
        self.assertEqual(st, 200)

        # Old token revoked on password reset
        st, _ = self._req("GET", "/api/v2/account", token=token)
        self.assertEqual(st, 401)

        # Login with new password works, then logout revokes token
        st, login2 = self._req("POST", "/api/v2/auth/login", body={"email": email, "password": "newstrongpassword2"})
        self.assertEqual(st, 200)
        token2 = login2["token"]
        st, _ = self._req("POST", "/api/v2/auth/logout", token=token2)
        self.assertEqual(st, 200)
        st, _ = self._req("GET", "/api/v2/account", token=token2)
        self.assertEqual(st, 401)

    def test_smtp_missing_without_dev_mode_returns_503(self):
        email = f"nosmtp-{uuid.uuid4().hex[:12]}@example.com"
        old_dev = os.environ.get("KAPSULA_DEV_MODE")
        old_smtp = os.environ.get("KAPSULA_SMTP_HOST")
        try:
            os.environ["KAPSULA_DEV_MODE"] = "0"
            os.environ["KAPSULA_SMTP_HOST"] = ""
            st, err = self._req("POST", "/api/v2/auth/register", body={"email": email, "password": "password123"})
            self.assertEqual(st, 503)
            self.assertEqual(err["detail"]["code"], "smtp_not_configured")
            with db.get_conn() as conn:
                self.assertIsNone(db.get_user_by_email(conn, email))
        finally:
            if old_dev is None:
                os.environ.pop("KAPSULA_DEV_MODE", None)
            else:
                os.environ["KAPSULA_DEV_MODE"] = old_dev
            if old_smtp is None:
                os.environ.pop("KAPSULA_SMTP_HOST", None)
            else:
                os.environ["KAPSULA_SMTP_HOST"] = old_smtp

    def test_v2_sync_cursor_pagination_and_conflicts(self):
        _, login_resp = self._create_verified_user_and_login()
        token = login_resp["token"]
        vault_id = f"v2vault-{uuid.uuid4().hex}"

        folder_id = str(uuid.uuid4())
        n1, n2, n3 = str(uuid.uuid4()), str(uuid.uuid4()), str(uuid.uuid4())
        st, push = self._req(
            "POST",
            "/api/v2/sync/push",
            token=token,
            vault_id=vault_id,
            body={
                "folders": [{
                    "id": folder_id, "parent_id": None, "encrypted_name": "f1",
                    "depth": 0, "created_at": 1000, "updated_at": 1000, "deleted": False, "version": 1,
                }],
                "notes": [
                    {"id": n1, "folder_id": folder_id, "encrypted_title": "t1", "encrypted_content": "c1", "created_at": 1000, "updated_at": 1000, "deleted": False, "version": 1},
                    {"id": n2, "folder_id": folder_id, "encrypted_title": "t2", "encrypted_content": "c2", "created_at": 1000, "updated_at": 1000, "deleted": False, "version": 1},
                    {"id": n3, "folder_id": folder_id, "encrypted_title": "t3", "encrypted_content": "c3", "created_at": 1000, "updated_at": 1000, "deleted": False, "version": 1},
                ],
            },
        )
        self.assertEqual(st, 200, push)
        self.assertEqual(len(push["applied_notes"]), 3)

        # Page 1: limit=2 -> has_more=True
        st, p1 = self._req("GET", "/api/v2/sync?since=0&limit=2", token=token, vault_id=vault_id)
        self.assertEqual(st, 200)
        self.assertTrue(p1["has_more"])
        count1 = len(p1["folders"]) + len(p1["notes"])
        self.assertEqual(count1, 2)

        # Page 2: since=next_cursor, limit=2 -> remaining 2 items, has_more=False
        st, p2 = self._req("GET", f"/api/v2/sync?since={p1['next_cursor']}&limit=2", token=token, vault_id=vault_id)
        self.assertEqual(st, 200)
        self.assertFalse(p2["has_more"])
        count2 = len(p2["folders"]) + len(p2["notes"])
        self.assertEqual(count2, 2)

        # Page 3: empty
        st, p3 = self._req("GET", f"/api/v2/sync?since={p2['next_cursor']}&limit=2", token=token, vault_id=vault_id)
        self.assertEqual(st, 200)
        self.assertFalse(p3["has_more"])
        self.assertEqual(p3["notes"], [])
        self.assertEqual(p3["folders"], [])

        # Optimistic conflict on note n1
        st, push_ok = self._req(
            "POST", "/api/v2/sync/push", token=token, vault_id=vault_id,
            body={"notes": [{"id": n1, "folder_id": folder_id, "encrypted_title": "t1v2", "encrypted_content": "c1v2", "created_at": 1000, "updated_at": 2000, "deleted": False, "version": 2, "base_version": 1}]},
        )
        self.assertEqual(st, 200)
        self.assertEqual(push_ok["applied_notes"][0]["version"], 2)

        st, push_conflict = self._req(
            "POST", "/api/v2/sync/push", token=token, vault_id=vault_id,
            body={"notes": [{"id": n1, "folder_id": folder_id, "encrypted_title": "stale", "encrypted_content": "stale", "created_at": 1000, "updated_at": 2500, "deleted": False, "version": 2, "base_version": 1}]},
        )
        self.assertEqual(st, 200)
        self.assertEqual(len(push_conflict["conflicts"]), 1)
        self.assertEqual(push_conflict["conflicts"][0]["note_id"], n1)

    def test_user_isolation_and_vault_id_binding(self):
        _, user_a = self._create_verified_user_and_login()
        _, user_b = self._create_verified_user_and_login()
        vault_a = f"vaultA-{uuid.uuid4().hex}"
        vault_b = f"vaultB-{uuid.uuid4().hex}"
        att_id = str(uuid.uuid4())
        note_id = str(uuid.uuid4())

        st, _ = self._req(
            "POST", "/api/v2/sync/push", token=user_a["token"], vault_id=vault_a,
            body={
                "notes": [{"id": note_id, "folder_id": None, "encrypted_title": "secretA", "encrypted_content": "bodyA", "created_at": 1000, "updated_at": 1000, "deleted": False, "version": 1}],
                "attachments": [{"id": att_id, "note_id": note_id, "mime_type": "image/png", "encrypted_file_name": "a.png", "size_bytes": 0, "created_at": 1000, "deleted": False}],
            },
        )
        self.assertEqual(st, 200)
        st, _ = self._req("PUT", f"/api/v2/attachments/{att_id}", token=user_a["token"], vault_id=vault_a, raw_bytes=b"\x01\x02\x03\x04")
        self.assertEqual(st, 200)

        # User A with a different X-Vault-Id -> 409
        st, err = self._req("GET", "/api/v2/sync?since=0", token=user_a["token"], vault_id=f"other-{uuid.uuid4().hex}")
        self.assertEqual(st, 409)
        self.assertEqual(err["detail"]["code"], "vault_id_mismatch")

        # User B cannot see User A's note or attachment
        st, pull_b = self._req("GET", "/api/v2/sync?since=0", token=user_b["token"], vault_id=vault_b)
        self.assertEqual(st, 200)
        self.assertEqual(pull_b["notes"], [])
        st, _ = self._req("GET", f"/api/v2/attachments/{att_id}", token=user_b["token"])
        self.assertEqual(st, 404)

    def test_binary_attachments_put_get_delete(self):
        _, user = self._create_verified_user_and_login()
        vault_id = f"attvault-{uuid.uuid4().hex}"
        att_id = str(uuid.uuid4())
        note_id = str(uuid.uuid4())

        # Push metadata
        st, _ = self._req(
            "POST", "/api/v2/sync/push", token=user["token"], vault_id=vault_id,
            body={"attachments": [{"id": att_id, "note_id": note_id, "mime_type": "application/octet-stream", "encrypted_file_name": "enc_f", "size_bytes": 0, "created_at": 1000, "deleted": False}]},
        )
        self.assertEqual(st, 200)

        payload = os.urandom(1024)
        st, put_resp = self._req("PUT", f"/api/v2/attachments/{att_id}", token=user["token"], vault_id=vault_id, raw_bytes=payload)
        self.assertEqual(st, 200)
        self.assertEqual(put_resp["size_bytes"], 1024)

        st, got_bytes = self._req("GET", f"/api/v2/attachments/{att_id}", token=user["token"], vault_id=vault_id)
        self.assertEqual(st, 200)
        self.assertEqual(got_bytes, payload)

        # Sync pull returns metadata with size_bytes and no base64
        st, pull = self._req("GET", "/api/v2/sync?since=0", token=user["token"], vault_id=vault_id)
        self.assertEqual(st, 200)
        self.assertEqual(len(pull["attachments"]), 1)
        self.assertEqual(pull["attachments"][0]["size_bytes"], 1024)
        self.assertNotIn("encrypted_data_b64", pull["attachments"][0])

        # Delete via metadata push -> GET returns 404
        st, _ = self._req(
            "POST", "/api/v2/sync/push", token=user["token"], vault_id=vault_id,
            body={"attachments": [{"id": att_id, "note_id": note_id, "mime_type": "application/octet-stream", "encrypted_file_name": "enc_f", "size_bytes": 0, "created_at": 1000, "deleted": True}]},
        )
        self.assertEqual(st, 200)
        st, _ = self._req("GET", f"/api/v2/attachments/{att_id}", token=user["token"], vault_id=vault_id)
        self.assertEqual(st, 404)

    def test_storage_limit_and_subscription_expiry(self):
        email, user = self._create_verified_user_and_login()
        vault_id = f"limvault-{uuid.uuid4().hex}"

        # Set limit to 100 bytes
        rc = admin_cli.main(["set-plan", email, "--limit-bytes", "100"])
        self.assertEqual(rc, 0)

        big_note_id = str(uuid.uuid4())
        st, err = self._req(
            "POST", "/api/v2/sync/push", token=user["token"], vault_id=vault_id,
            body={"notes": [{"id": big_note_id, "folder_id": None, "encrypted_title": "A" * 60, "encrypted_content": "B" * 60, "created_at": 1000, "updated_at": 1000, "deleted": False, "version": 1}]},
        )
        self.assertEqual(st, 413)
        self.assertEqual(err["detail"]["code"], "storage_limit_exceeded")
        self.assertEqual(err["detail"]["limit_bytes"], 100)

        # Verify rollback: note was NOT persisted
        st, pull = self._req("GET", "/api/v2/sync?since=0", token=user["token"], vault_id=vault_id)
        self.assertEqual(st, 200)
        self.assertEqual(pull["notes"], [])

        # Expire subscription
        past_ms = int(time.time() * 1000) - 60_000
        rc = admin_cli.main(["set-plan", email, "--expires-at", str(past_ms)])
        self.assertEqual(rc, 0)

        st, err = self._req(
            "POST", "/api/v2/sync/push", token=user["token"], vault_id=vault_id,
            body={"notes": [{"id": str(uuid.uuid4()), "folder_id": None, "encrypted_title": "a", "encrypted_content": "b", "created_at": 1000, "updated_at": 1000, "deleted": False, "version": 1}]},
        )
        self.assertEqual(st, 402)
        self.assertEqual(err["detail"]["code"], "subscription_expired")

        # Reading sync and account is still allowed
        st, _ = self._req("GET", "/api/v2/sync?since=0", token=user["token"], vault_id=vault_id)
        self.assertEqual(st, 200)
        st, _ = self._req("GET", "/api/v2/account", token=user["token"])
        self.assertEqual(st, 200)

    def test_account_and_device_revoke(self):
        email, d1 = self._create_verified_user_and_login(password="password123", device_name="Phone1")
        st, d2 = self._req("POST", "/api/v2/auth/login", body={"email": email, "password": "password123", "device_name": "Tablet2"})
        self.assertEqual(st, 200)

        st, acc = self._req("GET", "/api/v2/account", token=d1["token"])
        self.assertEqual(st, 200)
        self.assertEqual(acc["email"], email)
        self.assertEqual(len(acc["devices"]), 2)
        current_ids = [d["id"] for d in acc["devices"] if d["current"]]
        self.assertEqual(current_ids, [d1["device_id"]])

        # Cannot revoke current device
        st, _ = self._req("POST", f"/api/v2/devices/{d1['device_id']}/revoke", token=d1["token"])
        self.assertEqual(st, 400)

        # Revoke d2
        st, _ = self._req("POST", f"/api/v2/devices/{d2['device_id']}/revoke", token=d1["token"])
        self.assertEqual(st, 200)

        # d2 token now fails with 401
        st, _ = self._req("GET", "/api/v2/account", token=d2["token"])
        self.assertEqual(st, 401)

    def test_cloud_mode_disables_index_and_db_download(self):
        old_cloud = os.environ.get("KAPSULA_CLOUD_MODE")
        try:
            os.environ["KAPSULA_CLOUD_MODE"] = "1"
            st, _ = self._req("GET", "/")
            self.assertEqual(st, 404)
            st, _ = self._req("GET", "/download/kapsula.db")
            self.assertEqual(st, 404)
        finally:
            if old_cloud is None:
                os.environ.pop("KAPSULA_CLOUD_MODE", None)
            else:
                os.environ["KAPSULA_CLOUD_MODE"] = old_cloud

    def test_admin_cli_block_unblock_and_list(self):
        email, d1 = self._create_verified_user_and_login(password="password123")
        self.assertEqual(admin_cli.main(["block", email]), 0)
        st, err = self._req("GET", "/api/v2/account", token=d1["token"])
        self.assertEqual(st, 403)
        self.assertEqual(err["detail"]["code"], "account_blocked")

        self.assertEqual(admin_cli.main(["unblock", email]), 0)
        st, _ = self._req("GET", "/api/v2/account", token=d1["token"])
        self.assertEqual(st, 200)
        self.assertEqual(admin_cli.main(["list"]), 0)


if __name__ == "__main__":
    unittest.main()
