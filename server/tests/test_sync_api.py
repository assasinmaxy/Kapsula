import json
import os
import unittest
import urllib.error
import urllib.request
import uuid
from concurrent.futures import ThreadPoolExecutor

BASE_URL = os.environ.get("KAPSULA_TEST_URL", "http://127.0.0.1:8080")


def api_request(method: str, path: str, body=None, vault_id=None, raw_bytes=None):
    headers = {}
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

    def test_vault_id_validation_without_server_token(self):
        # No server token required — only valid X-Vault-Id isolates vaults
        status, _ = api_request("GET", "/api/v1/sync?since=0", vault_id=self.vault_id)
        self.assertEqual(status, 200)

        status, _ = api_request("GET", "/api/v1/sync?since=0", vault_id="short")
        self.assertEqual(status, 400)

        status, _ = api_request("GET", "/api/v1/sync?since=0", vault_id="../etc/passwd123456")
        self.assertEqual(status, 400)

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
