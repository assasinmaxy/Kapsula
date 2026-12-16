import json
import os
import unittest
import urllib.error
import urllib.request
import uuid
from concurrent.futures import ThreadPoolExecutor


def load_token() -> str:
    env_path = os.path.join(os.path.dirname(__file__), "..", ".env")
    with open(env_path, "r", encoding="utf-8") as f:
        for line in f:
            if line.startswith("KAPSULA_SERVER_TOKEN="):
                return line.split("=", 1)[1].strip()
    return os.environ.get("KAPSULA_SERVER_TOKEN", "")


BASE_URL = os.environ.get("KAPSULA_TEST_URL", "http://127.0.0.1:8080")
TOKEN = load_token()


def api_request(method: str, path: str, body=None, token=TOKEN, vault_id=None):
    headers = {"Content-Type": "application/json"}
    if token is not None:
        headers["Authorization"] = f"Bearer {token}"
    if vault_id is not None:
        headers["X-Vault-Id"] = vault_id
    data = json.dumps(body).encode("utf-8") if body is not None else None
    req = urllib.request.Request(f"{BASE_URL}{path}", data=data, headers=headers, method=method)
    try:
        with urllib.request.urlopen(req, timeout=10) as resp:
            return resp.status, json.loads(resp.read().decode("utf-8"))
    except urllib.error.HTTPError as e:
        return e.code, json.loads(e.read().decode("utf-8"))


class KapsulaServerSyncTest(unittest.TestCase):
    def setUp(self):
        self.vault_id = f"testvault-{uuid.uuid4().hex}"

    def test_health_ok(self):
        status, body = api_request("GET", "/health", token=None, vault_id=None)
        self.assertEqual(status, 200)
        self.assertEqual(body["status"], "ok")

    def test_auth_errors(self):
        status, _ = api_request("GET", "/api/v1/sync?since=0", token=None, vault_id=self.vault_id)
        self.assertEqual(status, 401)

        status, _ = api_request("GET", "/api/v1/sync?since=0", token="wrong-token", vault_id=self.vault_id)
        self.assertEqual(status, 403)

        status, _ = api_request("GET", "/api/v1/sync?since=0", token=TOKEN, vault_id="short")
        self.assertEqual(status, 400)

    def test_push_pull_and_conflict_flow(self):
        folder_id = str(uuid.uuid4())
        note_id = str(uuid.uuid4())
        backup_id = str(uuid.uuid4())

        # 1. Push folder, note, backup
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
            },
            vault_id=self.vault_id,
        )
        self.assertEqual(status, 200)
        self.assertEqual(len(push1["applied_folders"]), 1)
        self.assertEqual(len(push1["applied_notes"]), 1)
        self.assertEqual(push1["applied_backups"], [backup_id])
        self.assertEqual(push1["conflicts"], [])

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
