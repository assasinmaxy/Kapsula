# Kapsula Sync Server

Sync server for the Kapsula notebook (PostgreSQL + FastAPI).
The server never stores encryption keys: all notes, folders, backups, and attachments arrive from devices already encrypted.

## Quick start (Docker + PostgreSQL)

```bash
chmod +x install.sh
./install.sh
```

The script generates passwords and a token (`POSTGRES_PASSWORD`, `KAPSULA_SERVER_TOKEN`), saves them to `.env`, and starts PostgreSQL and the server on the chosen port (default `8080`).

## Environment variables

- `KAPSULA_DATABASE_URL`: PostgreSQL connection string (`postgresql://user:pass@host:5432/db`).
- `KAPSULA_WORKERS`: number of `uvicorn` workers (default `2`).
- `KAPSULA_SERVER_TOKEN`: bearer token for the v1 self-hosted endpoints (`/api/v1/*`). Required when `KAPSULA_DEV_MODE=0` (server fails closed with HTTP 503 if unset).
- `KAPSULA_TRUSTED_PROXIES`: comma-separated list of trusted reverse-proxy IPs/CIDRs whose `X-Forwarded-For` header is trusted (default `127.0.0.1,::1,172.16.0.0/12,10.0.0.0/8,192.168.0.0/16`).
- `KAPSULA_BIND_ADDR`: host interface for `docker-compose.yml` port binding (default `127.0.0.1`).
- `KAPSULA_AUTO_CAPTURE`: `1` (default) automatically adds the first connecting device to `data/allowed_vaults.txt`.
- `KAPSULA_ALLOWED_VAULTS_FILE`: path to the allowlist file (default `/data/allowed_vaults.txt`).
- `KAPSULA_FCM_SERVICE_ACCOUNT_FILE`: path to the Firebase service-account JSON file used to send silent FCM push notifications about new changes (empty by default).
- `KAPSULA_FCM_ENABLED`: explicit FCM push toggle (`1`/`0`). Enabled automatically when `KAPSULA_FCM_SERVICE_ACCOUNT_FILE` is set and exists.

### FCM push notifications (optional)

Without a configured Firebase service account, push notifications are disabled (the server runs in no-op mode) and regular pull sync keeps working as before. Push messages never contain note content: the server only sends a `sync_changed` signal, and devices then fetch the encrypted data themselves.

When running via `docker-compose.yml`, place the service JSON file at `server/data/firebase-service-account.json` (this directory is mounted into the container as `/data`) and set in `server/.env`:

```env
KAPSULA_FCM_SERVICE_ACCOUNT_FILE=/data/firebase-service-account.json
KAPSULA_FCM_ENABLED=1
```

## Device allowlist (`allowed_vaults.txt`)

- The first device that connects with a valid `KAPSULA_SERVER_TOKEN` is added to `data/allowed_vaults.txt` automatically (when `KAPSULA_AUTO_CAPTURE=1`).
- All subsequent devices are rejected with `HTTP 403` until you add them manually.
- To add a second device without losing data from existing devices:
  1. Try connecting once from the new device.
  2. Copy its `vault_id` from the logs: `docker compose logs kapsula-server`.
  3. Append a new line to the end of `data/allowed_vaults.txt` (for example: `<vault_id> # phone-2`) without removing existing lines.
  4. The file reloads automatically; no container restart is required.
- Removing a line from `data/allowed_vaults.txt` only blocks sync for that device and does not delete its encrypted data from the server.

## Encryption and residual metadata

What is **encrypted client-side** (the server only stores ciphertext and never receives your encryption key):
- Note titles and bodies (including note backups).
- Folder names.
- Attachment file names and binary bodies.

What **metadata remains visible** on the server:
- Attachment `mime_type` and ciphertext sizes (`size_bytes`).
- Creation/update timestamps and sync sequence numbers.
- Folder hierarchy (`parent_id` and `depth`).
- Object counts (notes, folders, backups, attachments) and vault/device IDs.
- Cloud account email address (in v2 account mode).

## Admin CLI

```bash
python -m app.admin create-user user@example.com secretpass --plan pro --limit-mb 1024
python -m app.admin set-plan user@example.com --plan free --limit-mb 250 --forever
python -m app.admin set-password user@example.com newsecretpass
python -m app.admin block user@example.com
python -m app.admin unblock user@example.com
python -m app.admin list
```
