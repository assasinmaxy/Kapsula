import json
import os
import unittest
import urllib.error
import urllib.request
import uuid
from concurrent.futures import ThreadPoolExecutor

BASE_URL = os.environ.get("KAPSULA_TEST_URL", "http://127.0.0.1:8080")
SERVER_TEST_TOKEN = os.environ.get("KAPSULA_TEST_TOKEN", "").strip()


def api_request(method: str, path: str, body=None, vault_id=None, raw_bytes=None, auth=None, no_auth=False):
    headers = {}
    if vault_id is not None:
        headers["X-Vault-Id"] = vault_id
    if auth is not None:
        headers["Authorization"] = f"Bearer {auth}"
    elif no_auth:
        pass  # explicitly unauthenticated call
    elif SERVER_TEST_TOKEN:
        headers["Authorization"] = f"Bearer {SERVER_TEST_TOKEN}"
    if raw_bytes is not None:
        headers["Content-Type"] = "application/octet-stream"
        data = raw_bytes
    elif body is not None:
        headers["Content-Type"] = "application/json"
        data = json.dumps(body).encode("utf-8")
    else:
        data = None

    req = urllib.request.Request(f"{BASE_URL}{path}", data=data, headers=headers, method=method)
    try:
        with urllib.request.urlopen(req, timeout=10) as resp:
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


class KapsulaServerSyncTest(unittest.TestCase):
    def setUp(self):
        self.vault_id = f"testvault-{uuid.uuid4().hex}"

    def test_health_and_index_ok(self):
        status, body = api_request("GET", "/health")
        self.assertEqual(status, 200)
        self.assertEqual(body["status"], "ok")

        status_idx, html_bytes = api_request("GET", "/")
        self.assertEqual(status_idx, 200)
        self.assertIn(b"Kapsula Sync Server", html_bytes)
        self.assertIn(b"openssl enc -d -aes-256-cbc", html_bytes)

    def test_payload_limits(self):
        """With small limit overrides on the test server, oversized snapshot and
        attachment payloads are rejected with 413."""
        snap_limit = int(os.environ.get("KAPSULA_TEST_MAX_SNAPSHOT_BYTES", "0"))
        att_limit = int(os.environ.get("KAPSULA_TEST_MAX_ATTACHMENT_B64_LEN", "0"))
        if not snap_limit and not att_limit:
            self.skipTest("limit overrides not configured for this test server")
        if snap_limit:
            big = b"Salted__" + b"0" * (snap_limit + 16)
            status, _ = api_request(
                "POST", "/api/v1/vault/snapshot", raw_bytes=big, vault_id=self.vault_id
            )
            self.assertEqual(status, 413)
            status, _ = api_request(
                "POST", "/api/v1/vault/snapshot", raw_bytes=b"Salted__" + b"0" * 16,
                vault_id=self.vault_id
            )
            self.assertEqual(status, 200)
        if att_limit:
            attachment_id = str(uuid.uuid4())
            note_id = str(uuid.uuid4())
            status, _ = api_request(
                "POST",
                "/api/v1/sync/push",
                body={"attachments": [{
                    "id": attachment_id,
                    "note_id": note_id,
                    "mime_type": "image/jpeg",
                    "encrypted_file_name": "enc",
                    "encrypted_data_b64": "A" * (att_limit + 1),
                    "created_at": 1000,
                    "deleted": False,
                }]},
                vault_id=self.vault_id,
            )
            self.assertEqual(status, 413)

    def test_sync_cursor_does_not_skip_rapid_writes(self):
        """Two pushes in quick succession (same millisecond) must both be
        visible when pulling from the previous sync_cursor."""
        folder_id = str(uuid.uuid4())
        status, push = api_request(
            "POST", "/api/v1/sync/push",
            body={"folders": [{
                "id": folder_id, "parent_id": None, "encrypted_name": "f0",
                "depth": 0, "created_at": 1000, "updated_at": 1000,
                "deleted": False, "version": 1,
            }]},
            vault_id=self.vault_id,
        )
        self.assertEqual(status, 200)
        status, pull = api_request("GET", "/api/v1/sync?since=0", vault_id=self.vault_id)
        self.assertEqual(status, 200)
        cursor = pull["sync_cursor"]
        self.assertGreater(cursor, 0)

        ids = [str(uuid.uuid4()), str(uuid.uuid4())]
        for i, nid in enumerate(ids):
            status, _ = api_request(
                "POST", "/api/v1/sync/push",
                body={"notes": [{
                    "id": nid, "folder_id": folder_id,
                    "encrypted_title": f"t{i}", "encrypted_content": f"c{i}",
                    "created_at": 1000, "updated_at": 1000,
                    "deleted": False, "version": 1,
                }]},
                vault_id=self.vault_id,
            )
            self.assertEqual(status, 200)

        status, pull2 = api_request(
            "GET", f"/api/v1/sync?since={cursor}", vault_id=self.vault_id
        )
        self.assertEqual(status, 200)
        got = {n["id"] for n in pull2["notes"]}
        self.assertEqual(got, set(ids))
        self.assertGreater(pull2["sync_cursor"], cursor)

        # A pull from the new cursor returns nothing new.
        status, pull3 = api_request(
            "GET", f"/api/v1/sync?since={pull2['sync_cursor']}", vault_id=self.vault_id
        )
        self.assertEqual(status, 200)
        self.assertEqual(pull3["notes"], [])
        self.assertEqual(pull3["folders"], [])

    def test_vault_id_validation_without_server_token(self):
        # Vault-id validation works regardless of token mode.
        status, _ = api_request("GET", "/api/v1/sync?since=0", vault_id=self.vault_id)
        self.assertEqual(status, 200)

        status, _ = api_request("GET", "/api/v1/sync?since=0", vault_id="short")
        self.assertEqual(status, 400)

        status, _ = api_request("GET", "/api/v1/sync?since=0", vault_id="../etc/passwd123456")
        self.assertEqual(status, 400)

    def test_download_endpoints_respect_server_token(self):
        """When a server token is configured, DB/snapshot downloads and the
        index page require the same Bearer credential as sync endpoints."""
        if SERVER_TEST_TOKEN:
            # Unauthenticated access is rejected.
            status, _ = api_request("GET", "/download/kapsula.db", no_auth=True)
            self.assertEqual(status, 401)
            status, _ = api_request("GET", "/download/snapshots/notavault.enc", no_auth=True)
            self.assertEqual(status, 401)
            status, _ = api_request("GET", "/", no_auth=True)
            self.assertEqual(status, 401)
            # With the correct token the endpoint is reached (404 means the
            # file is absent; a 401/403 would mean auth still failed).
            status, _ = api_request("GET", "/download/kapsula.db")
            self.assertIn(status, (200, 404))
            status, _ = api_request("GET", "/")
            self.assertEqual(status, 200)
        else:
            # No token configured: downloads stay public for self-hosted installs.
            status, _ = api_request("GET", "/download/kapsula.db")
            self.assertIn(status, (200, 404))
            status, _ = api_request("GET", "/")
            self.assertEqual(status, 200)

    def test_push_pull_attachments_and_conflict_flow(self):
        folder_id = str(uuid.uuid4())
        note_id = str(uuid.uuid4())
        backup_id = str(uuid.uuid4())
        attachment_id = str(uuid.uuid4())

        # 1. Push folder, note, backup, attachment (all encrypted client-side)
        status, push1 = api_request(
            "POST",
            "/api/v1/sync/push",
            body={
                "folders": [{
                    "id": folder_id,
                    "parent_id": None,
                    "encrypted_name": "enc_folder",
                    "depth": 0,
                    "created_at": 1000,
                    "updated_at": 1000,
                    "deleted": False,
                    "version": 1,
                }],
                "notes": [{
                    "id": note_id,
                    "folder_id": folder_id,
                    "encrypted_title": "enc_t1",
                    "encrypted_content": "enc_c1",
                    "created_at": 1000,
                    "updated_at": 1000,
                    "deleted": False,
                    "version": 1,
                }],
                "backups": [{
                    "id": backup_id,
                    "note_id": note_id,
                    "encrypted_title": "enc_t0",
                    "encrypted_content": "enc_c0",
                    "created_at": 900,
                    "deleted": False,
                }],
                "attachments": [{
                    "id": attachment_id,
                    "note_id": note_id,
                    "mime_type": "image/jpeg",
                    "encrypted_file_name": "enc_img_name",
                    "encrypted_data_b64": "ZW5jcnlwdGVkX2ltYWdlX2J5dGVz",
                    "created_at": 1000,
                    "deleted": False,
                }],
            },
            vault_id=self.vault_id,
        )
        self.assertEqual(status, 200)
        self.assertEqual(len(push1["applied_folders"]), 1)
        self.assertEqual(len(push1["applied_notes"]), 1)
        self.assertEqual(push1["applied_backups"], [backup_id])
        self.assertEqual(push1["applied_attachments"], [attachment_id])
        self.assertEqual(push1["conflicts"], [])

        # Pull back and verify attachment is returned
        status, pull = api_request("GET", "/api/v1/sync?since=0", vault_id=self.vault_id)
        self.assertEqual(status, 200)
        self.assertEqual(len(pull["attachments"]), 1)
        self.assertEqual(pull["attachments"][0]["id"], attachment_id)

        # 2. Push with matching base_version=1 -> version becomes 2
        status, push2 = api_request(
            "POST",
            "/api/v1/sync/push",
            body={
                "notes": [{
                    "id": note_id,
                    "folder_id": folder_id,
                    "encrypted_title": "enc_t2",
                    "encrypted_content": "enc_c2",
                    "created_at": 1000,
                    "updated_at": 2000,
                    "deleted": False,
                    "version": 2,
                    "base_version": 1,
                }]
            },
            vault_id=self.vault_id,
        )
        self.assertEqual(status, 200)
        self.assertEqual(push2["applied_notes"][0]["version"], 2)

        # 3. Push with stale base_version=1 -> conflict with note_id
        status, push3 = api_request(
            "POST",
            "/api/v1/sync/push",
            body={
                "notes": [{
                    "id": note_id,
                    "folder_id": folder_id,
                    "encrypted_title": "enc_t_stale",
                    "encrypted_content": "enc_c_stale",
                    "created_at": 1000,
                    "updated_at": 2500,
                    "deleted": False,
                    "version": 2,
                    "base_version": 1,
                }]
            },
            vault_id=self.vault_id,
        )
        self.assertEqual(status, 200)
        self.assertEqual(len(push3["conflicts"]), 1)
        self.assertEqual(push3["conflicts"][0]["note_id"], note_id)
        self.assertEqual(push3["conflicts"][0]["server_note"]["version"], 2)

        # 3b. Folder update with matching base_version=1 -> version 2;
        #     stale base_version=1 afterwards -> folder conflict.
        status, folder_push1 = api_request(
            "POST",
            "/api/v1/sync/push",
            body={
                "folders": [{
                    "id": folder_id,
                    "parent_id": None,
                    "encrypted_name": "enc_folder_renamed",
                    "depth": 0,
                    "created_at": 1000,
                    "updated_at": 3000,
                    "deleted": False,
                    "version": 2,
                    "base_version": 1,
                }]
            },
            vault_id=self.vault_id,
        )
        self.assertEqual(status, 200)
        self.assertEqual(folder_push1["applied_folders"][0]["version"], 2)
        self.assertEqual(folder_push1["folder_conflicts"], [])

        status, folder_push2 = api_request(
            "POST",
            "/api/v1/sync/push",
            body={
                "folders": [{
                    "id": folder_id,
                    "parent_id": None,
                    "encrypted_name": "enc_folder_stale",
                    "depth": 0,
                    "created_at": 1000,
                    "updated_at": 9000,
                    "deleted": False,
                    "version": 2,
                    "base_version": 1,
                }]
            },
            vault_id=self.vault_id,
        )
        self.assertEqual(status, 200)
        self.assertEqual(folder_push2["applied_folders"], [])
        self.assertEqual(len(folder_push2["folder_conflicts"]), 1)
        self.assertEqual(folder_push2["folder_conflicts"][0]["folder_id"], folder_id)
        self.assertEqual(
            folder_push2["folder_conflicts"][0]["server_folder"]["encrypted_name"],
            "enc_folder_renamed",
        )
        self.assertEqual(folder_push2["folder_conflicts"][0]["server_folder"]["version"], 2)


        # 4. Vault isolation check
        other_vault = f"othervault-{uuid.uuid4().hex}"
        status, pull_other = api_request("GET", "/api/v1/sync?since=0", vault_id=other_vault)
        self.assertEqual(status, 200)
        self.assertEqual(pull_other["notes"], [])
        self.assertEqual(pull_other["folders"], [])
        self.assertEqual(pull_other["attachments"], [])

    def test_encrypted_snapshot_upload_and_easy_download(self):
        # Reject non-OpenSSL plaintext payload
        status, _ = api_request(
            "POST",
            "/api/v1/vault/snapshot",
            raw_bytes=b"plain json not encrypted",
            vault_id=self.vault_id,
        )
        self.assertEqual(status, 400)

        # Accept OpenSSL Salted__ payload
        payload = b"Salted__12345678" + b"\xaa\xbb\xcc\xdd" * 16
        status, resp = api_request(
            "POST",
            "/api/v1/vault/snapshot",
            raw_bytes=payload,
            vault_id=self.vault_id,
        )
        self.assertEqual(status, 200)
        self.assertEqual(resp["bytes"], len(payload))

        # Download via API header
        status, downloaded = api_request("GET", "/api/v1/vault/snapshot", vault_id=self.vault_id)
        self.assertEqual(status, 200)
        self.assertEqual(downloaded, payload)

        # Download via easy browser URL listed on /
        status, downloaded_web = api_request("GET", resp["download_url"])
        self.assertEqual(status, 200)
        self.assertEqual(downloaded_web, payload)

        # Raw encrypted sqlite DB download also works
        status, db_bytes = api_request("GET", "/download/kapsula.db")
        self.assertEqual(status, 200)
        self.assertTrue(db_bytes.startswith(b"SQLite format 3\x00"))

    def test_concurrent_push_no_integrity_error(self):
        folder_id = str(uuid.uuid4())
        note_id = str(uuid.uuid4())
        payload = {
            "folders": [{
                "id": folder_id,
                "parent_id": None,
                "encrypted_name": "enc_f_race",
                "depth": 0,
                "created_at": 1000,
                "updated_at": 1000,
                "deleted": False,
                "version": 1,
            }],
            "notes": [{
                "id": note_id,
                "folder_id": folder_id,
                "encrypted_title": "enc_n_race",
                "encrypted_content": "enc_c_race",
                "created_at": 1000,
                "updated_at": 1000,
                "deleted": False,
                "version": 1,
            }],
            "backups": [],
        }

        def do_push(_):
            return api_request("POST", "/api/v1/sync/push", body=payload, vault_id=self.vault_id)

        with ThreadPoolExecutor(max_workers=6) as pool:
            results = list(pool.map(do_push, range(6)))

        for status, body in results:
            self.assertEqual(status, 200, f"Unexpected status {status}: {body}")


if __name__ == "__main__":
    unittest.main()
