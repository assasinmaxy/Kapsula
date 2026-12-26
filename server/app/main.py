import html
import logging
import os
import sqlite3
import tempfile
import threading
import time
import uuid

from fastapi import Depends, FastAPI, Header, HTTPException, Query, Request, status
from fastapi.responses import FileResponse, HTMLResponse, Response

from . import auth, config, db, push_service, v2_routes
from .models import (
    AttachmentItem,
    BackupItem,
    FolderConflict,
    FolderItem,
    NoteConflict,
    NoteItem,
    PushTokenRequest,
    SyncPullResponse,
    SyncPushRequest,
    SyncPushResponse,
)

logger = logging.getLogger("kapsula.main")

app = FastAPI(title="Kapsula Sync Server", version="1.10.0")
app.include_router(v2_routes.router)


def _is_cloud_mode() -> bool:
    return os.environ.get("KAPSULA_CLOUD_MODE", "0").strip() in ("1", "true", "TRUE", "yes")


def snapshot_path(vault_id: str) -> str:
    safe_id = auth.sanitize_vault_id(vault_id)
    return os.path.join(config.SNAPSHOTS_DIR, f"{safe_id}.enc")


@app.on_event("startup")
def on_startup() -> None:
    db.init_db()


@app.get("/health")
def health():
    return {"status": "ok", "service": "kapsula-server", "version": "1.10.0"}


@app.get("/", response_class=HTMLResponse)
def index_page(_: None = Depends(auth.verify_auth_optional)):
    """Download page for self-hosted mode."""
    if _is_cloud_mode():
        raise HTTPException(status_code=404, detail="Not found")
    os.makedirs(config.SNAPSHOTS_DIR, exist_ok=True)
    snapshots = sorted(
        f
        for f in os.listdir(config.SNAPSHOTS_DIR)
        if f.endswith(".enc") and os.path.isfile(os.path.join(config.SNAPSHOTS_DIR, f))
    )
    rows = []
    for fname in snapshots:
        fpath = os.path.join(config.SNAPSHOTS_DIR, fname)
        size_kb = max(1, os.path.getsize(fpath) // 1024)
        mtime = time.strftime("%Y-%m-%d %H:%M:%S UTC", time.gmtime(os.path.getmtime(fpath)))
        escaped = html.escape(fname)
        rows.append(
            f'<li><a href="/download/snapshots/{escaped}">{escaped}</a> '
            f'({size_kb} KB, updated {mtime})</li>'
        )
    snapshots_html = "\n".join(rows) if rows else "<li>No encrypted snapshots uploaded yet.</li>"
    db_link = (
        '<p><a href="/download/kapsula.db">Download raw encrypted SQLite database (kapsula.db)</a></p>'
        if os.path.isfile(config.DB_PATH)
        else ""
    )
    page = f"""<!doctype html>
<html lang="en">
<head>
  <meta charset="utf-8" />
  <meta name="viewport" content="width=device-width, initial-scale=1" />
  <title>Kapsula Encrypted Vault Server</title>
  <style>
    body {{ font-family: system-ui, sans-serif; max-width: 760px; margin: 2rem auto; padding: 0 1rem; line-height: 1.5; }}
    code, pre {{ background: #f4f4f6; padding: 0.2rem 0.4rem; border-radius: 4px; }}
    pre {{ padding: 0.75rem; overflow-x: auto; }}
  </style>
</head>
<body>
  <h1>Kapsula Sync Server</h1>
  <p>This server stores <strong>only encrypted data</strong>. It never receives your encryption key or password and cannot decrypt your notes.</p>
  <h2>Encrypted Vault Snapshots (OpenSSL AES-256-CBC + PBKDF2)</h2>
  <ul>{snapshots_html}</ul>
  {db_link}
  <h3>Two-factor decrypt offline without the app (requires BOTH password and key)</h3>
  <p>Step 1: decrypt your master key from <code>kapsula-key.enc.txt</code>:</p>
  <pre>KEY=$(grep '^U2FsdGVkX1' kapsula-key.enc.txt | base64 -d | openssl enc -d -aes-256-cbc -pbkdf2 -iter 600000 -md sha256)</pre>
  <p>Step 2: decrypt both layers of the vault archive:</p>
  <pre>openssl enc -d -aes-256-cbc -pbkdf2 -iter 600000 -md sha256 -in kapsula-vault.enc | \\
  openssl enc -d -aes-256-cbc -pbkdf2 -iter 600000 -md sha256 -pass pass:"$KEY" -out kapsula-vault.json</pre>
</body>
</html>"""
    return HTMLResponse(content=page)


@app.get("/download/kapsula.db")
def download_raw_db(_: None = Depends(auth.verify_auth_optional)):
    if _is_cloud_mode():
        raise HTTPException(status_code=404, detail="Not found")
    tmp = tempfile.NamedTemporaryFile(prefix="kapsula_export_", suffix=".db", delete=False)
    tmp_path = tmp.name
    tmp.close()
    try:
        if os.path.isfile(config.DB_PATH):
            src = sqlite3.connect(config.DB_PATH)
            dst = sqlite3.connect(tmp_path)
            try:
                src.backup(dst)
            finally:
                dst.close()
                src.close()
        else:
            conn = sqlite3.connect(tmp_path)
            try:
                conn.execute("CREATE TABLE kapsula_meta (key TEXT, value TEXT)")
                conn.execute(
                    "INSERT INTO kapsula_meta (key, value) VALUES (?, ?)",
                    ("server_version", app.version),
                )
                conn.execute(
                    "INSERT INTO kapsula_meta (key, value) VALUES (?, ?)",
                    ("created_at", str(int(time.time()))),
                )
                conn.commit()
            finally:
                conn.close()
        with open(tmp_path, "rb") as f:
            data = f.read()
    finally:
        try:
            os.remove(tmp_path)
        except OSError:
            pass
    return Response(
        content=data,
        media_type="application/x-sqlite3",
        headers={"Content-Disposition": 'attachment; filename="kapsula.db"'},
    )


@app.get("/download/snapshots/{filename}")
def download_snapshot_by_name(
    filename: str,
    x_vault_id: str | None = Header(default=None),
    _: None = Depends(auth.verify_auth_optional),
):
    if not filename.endswith(".enc"):
        raise HTTPException(status_code=400, detail="Invalid snapshot name")
    vault_id = auth.sanitize_vault_id(filename[:-4])
    if x_vault_id is not None and x_vault_id.strip():
        caller_vault_id = auth.sanitize_vault_id(x_vault_id)
        if caller_vault_id != vault_id:
            raise HTTPException(status_code=status.HTTP_403_FORBIDDEN, detail="Vault ID mismatch")
    path = snapshot_path(vault_id)
    if not os.path.isfile(path):
        raise HTTPException(status_code=404, detail="Snapshot not found")
    return FileResponse(
        path=path,
        media_type="application/octet-stream",
        filename=f"kapsula-{vault_id}.enc",
    )


@app.post("/api/v1/vault/snapshot")
async def upload_vault_snapshot(
    request: Request,
    vault_id: str = Depends(auth.verify_auth),
):
    content_length = auth.parse_content_length(request.headers.get("content-length"))
    if content_length is not None and content_length > config.MAX_SNAPSHOT_BYTES:
        raise HTTPException(
            status_code=status.HTTP_413_REQUEST_ENTITY_TOO_LARGE,
            detail=f"Snapshot exceeds the {config.MAX_SNAPSHOT_BYTES}-byte limit",
        )
    body = await request.body()
    if len(body) > config.MAX_SNAPSHOT_BYTES:
        raise HTTPException(
            status_code=status.HTTP_413_REQUEST_ENTITY_TOO_LARGE,
            detail=f"Snapshot exceeds the {config.MAX_SNAPSHOT_BYTES}-byte limit",
        )
    if len(body) < 16 or body[:8] != b"Salted__":
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail="Snapshot must be an OpenSSL Salted__ encrypted payload",
        )
    target = snapshot_path(vault_id)
    os.makedirs(config.SNAPSHOTS_DIR, exist_ok=True)
    tmp_path = f"{target}.tmp.{os.getpid()}.{threading.get_ident()}.{uuid.uuid4().hex}"
    with open(tmp_path, "wb") as f:
        f.write(body)
    os.replace(tmp_path, target)
    return {
        "status": "ok",
        "vault_id": vault_id,
        "bytes": len(body),
        "download_url": f"/download/snapshots/{vault_id}.enc",
    }


@app.get("/api/v1/vault/snapshot")
def download_vault_snapshot(vault_id: str = Depends(auth.verify_auth)):
    path = snapshot_path(vault_id)
    if not os.path.isfile(path):
        raise HTTPException(status_code=404, detail="Encrypted vault snapshot not found yet")
    return FileResponse(
        path=path,
        media_type="application/octet-stream",
        filename=f"kapsula-{vault_id}.enc",
    )


@app.get("/api/v1/sync", response_model=SyncPullResponse)
def sync_pull(
    request: Request,
    since: int = Query(default=0, ge=0),
    vault_id: str = Depends(auth.verify_auth),
):
    auth.check_sync_rate_limit(vault_id, request)
    now_ms = int(time.time() * 1000)
    with db.get_conn() as conn:
        conn.execute("SET TRANSACTION ISOLATION LEVEL REPEATABLE READ")
        folders_rows = conn.execute(
            """
            SELECT id, parent_id, encrypted_name, depth, created_at, updated_at, deleted, version
            FROM folders
            WHERE owner_id = '' AND vault_id = %s AND server_updated_at > %s
            ORDER BY depth ASC, updated_at ASC
            """,
            (vault_id, since),
        ).fetchall()

        notes_rows = conn.execute(
            """
            SELECT id, folder_id, encrypted_title, encrypted_content, created_at, updated_at, deleted, version
            FROM notes
            WHERE owner_id = '' AND vault_id = %s AND server_updated_at > %s
            ORDER BY updated_at ASC
            """,
            (vault_id, since),
        ).fetchall()

        backups_rows = conn.execute(
            """
            SELECT id, note_id, encrypted_title, encrypted_content, created_at, deleted
            FROM note_backups
            WHERE owner_id = '' AND vault_id = %s AND server_updated_at > %s
            ORDER BY created_at ASC
            """,
            (vault_id, since),
        ).fetchall()

        attachments_rows = conn.execute(
            """
            SELECT id, note_id, mime_type, encrypted_file_name, encrypted_data_b64, created_at, deleted
            FROM attachments
            WHERE owner_id = '' AND vault_id = %s AND server_updated_at > %s
            ORDER BY created_at ASC
            """,
            (vault_id, since),
        ).fetchall()

        clock_row = conn.execute(
            "SELECT value FROM server_meta WHERE key = 'server_clock'"
        ).fetchone()
        sync_cursor = int(clock_row["value"]) if clock_row else 0

    return SyncPullResponse(
        server_time=now_ms,
        sync_cursor=sync_cursor,
        folders=[
            FolderItem(
                id=r["id"],
                parent_id=r["parent_id"],
                encrypted_name=r["encrypted_name"],
                depth=r["depth"],
                created_at=r["created_at"],
                updated_at=r["updated_at"],
                deleted=bool(r["deleted"]),
                version=r["version"],
            )
            for r in folders_rows
        ],
        notes=[
            NoteItem(
                id=r["id"],
                folder_id=r["folder_id"],
                encrypted_title=r["encrypted_title"],
                encrypted_content=r["encrypted_content"],
                created_at=r["created_at"],
                updated_at=r["updated_at"],
                deleted=bool(r["deleted"]),
                version=r["version"],
            )
            for r in notes_rows
        ],
        backups=[
            BackupItem(
                id=r["id"],
                note_id=r["note_id"],
                encrypted_title=r["encrypted_title"],
                encrypted_content=r["encrypted_content"],
                created_at=r["created_at"],
                deleted=bool(r["deleted"]),
            )
            for r in backups_rows
        ],
        attachments=[
            AttachmentItem(
                id=r["id"],
                note_id=r["note_id"],
                mime_type=r["mime_type"],
                encrypted_file_name=r["encrypted_file_name"],
                encrypted_data_b64=r["encrypted_data_b64"],
                created_at=r["created_at"],
                deleted=bool(r["deleted"]),
            )
            for r in attachments_rows
        ],
    )


@app.post("/api/v1/sync/push", response_model=SyncPushResponse)
def sync_push(
    payload: SyncPushRequest,
    request: Request,
    vault_id: str = Depends(auth.verify_auth),
):
    auth.check_sync_rate_limit(vault_id, request)
    content_length = auth.parse_content_length(request.headers.get("content-length"))
    if content_length is not None and content_length > config.MAX_PUSH_BODY_BYTES:
        raise HTTPException(
            status_code=status.HTTP_413_REQUEST_ENTITY_TOO_LARGE,
            detail=f"Push payload exceeds the {config.MAX_PUSH_BODY_BYTES}-byte limit",
        )
    applied_folders = []
    applied_notes = []
    applied_backups = []
    applied_attachments = []
    conflicts = []
    folder_conflicts = []

    with db.get_conn() as conn:
        db.acquire_owner_lock(conn, "", "")
        now_ms = db.next_server_ms(conn)

        for f in payload.folders:
            existing = conn.execute(
                """
                SELECT id, parent_id, encrypted_name, depth, created_at, updated_at, deleted, version
                FROM folders WHERE owner_id = '' AND vault_id = %s AND id = %s
                """,
                (vault_id, f.id),
            ).fetchone()
            if existing is None:
                new_ver = 1
                seq = db.next_sync_seq(conn)
                conn.execute(
                    """
                    INSERT INTO folders (owner_id, vault_id, id, parent_id, encrypted_name, depth, created_at, updated_at, server_updated_at, seq, deleted, version)
                    VALUES ('', %s, %s, %s, %s, %s, %s, %s, %s, %s, %s, %s)
                    """,
                    (
                        vault_id,
                        f.id,
                        f.parent_id,
                        f.encrypted_name,
                        f.depth,
                        f.created_at,
                        f.updated_at,
                        now_ms,
                        seq,
                        bool(f.deleted),
                        new_ver,
                    ),
                )
                applied_folders.append({"id": f.id, "version": new_ver})
            elif f.base_version == existing["version"]:
                new_ver = int(existing["version"]) + 1
                seq = db.next_sync_seq(conn)
                conn.execute(
                    """
                    UPDATE folders
                    SET parent_id = %s, encrypted_name = %s, depth = %s, updated_at = %s,
                        server_updated_at = %s, seq = %s, deleted = %s, version = %s
                    WHERE owner_id = '' AND vault_id = %s AND id = %s
                    """,
                    (
                        f.parent_id,
                        f.encrypted_name,
                        f.depth,
                        f.updated_at,
                        now_ms,
                        seq,
                        bool(f.deleted),
                        new_ver,
                        vault_id,
                        f.id,
                    ),
                )
                applied_folders.append({"id": f.id, "version": new_ver})
            else:
                folder_conflicts.append(
                    FolderConflict(
                        folder_id=f.id,
                        server_folder=FolderItem(
                            id=existing["id"],
                            parent_id=existing["parent_id"],
                            encrypted_name=existing["encrypted_name"],
                            depth=existing["depth"],
                            created_at=existing["created_at"],
                            updated_at=existing["updated_at"],
                            deleted=bool(existing["deleted"]),
                            version=existing["version"],
                        ),
                    )
                )

        for n in payload.notes:
            existing = conn.execute(
                """
                SELECT id, folder_id, encrypted_title, encrypted_content, created_at, updated_at, deleted, version
                FROM notes WHERE owner_id = '' AND vault_id = %s AND id = %s
                """,
                (vault_id, n.id),
            ).fetchone()
            if existing is None:
                new_ver = 1
                seq = db.next_sync_seq(conn)
                conn.execute(
                    """
                    INSERT INTO notes (owner_id, vault_id, id, folder_id, encrypted_title, encrypted_content, created_at, updated_at, server_updated_at, seq, deleted, version)
                    VALUES ('', %s, %s, %s, %s, %s, %s, %s, %s, %s, %s, %s)
                    """,
                    (
                        vault_id,
                        n.id,
                        n.folder_id,
                        n.encrypted_title,
                        n.encrypted_content,
                        n.created_at,
                        n.updated_at,
                        now_ms,
                        seq,
                        bool(n.deleted),
                        new_ver,
                    ),
                )
                applied_notes.append({"id": n.id, "version": new_ver})
            elif n.base_version == existing["version"]:
                new_ver = int(existing["version"]) + 1
                seq = db.next_sync_seq(conn)
                conn.execute(
                    """
                    UPDATE notes
                    SET folder_id = %s, encrypted_title = %s, encrypted_content = %s, updated_at = %s,
                        server_updated_at = %s, seq = %s, deleted = %s, version = %s
                    WHERE owner_id = '' AND vault_id = %s AND id = %s
                    """,
                    (
                        n.folder_id,
                        n.encrypted_title,
                        n.encrypted_content,
                        n.updated_at,
                        now_ms,
                        seq,
                        bool(n.deleted),
                        new_ver,
                        vault_id,
                        n.id,
                    ),
                )
                applied_notes.append({"id": n.id, "version": new_ver})
            else:
                conflicts.append(
                    NoteConflict(
                        note_id=n.id,
                        server_note=NoteItem(
                            id=existing["id"],
                            folder_id=existing["folder_id"],
                            encrypted_title=existing["encrypted_title"],
                            encrypted_content=existing["encrypted_content"],
                            created_at=existing["created_at"],
                            updated_at=existing["updated_at"],
                            deleted=bool(existing["deleted"]),
                            version=existing["version"],
                        ),
                    )
                )

        for b in payload.backups:
            seq = db.next_sync_seq(conn)
            conn.execute(
                """
                INSERT INTO note_backups (owner_id, vault_id, id, note_id, encrypted_title, encrypted_content, created_at, server_updated_at, seq, deleted)
                VALUES ('', %s, %s, %s, %s, %s, %s, %s, %s, %s)
                ON CONFLICT (owner_id, vault_id, id) DO UPDATE SET
                    deleted = EXCLUDED.deleted,
                    server_updated_at = EXCLUDED.server_updated_at,
                    seq = EXCLUDED.seq
                """,
                (
                    vault_id,
                    b.id,
                    b.note_id,
                    b.encrypted_title,
                    b.encrypted_content,
                    b.created_at,
                    now_ms,
                    seq,
                    bool(b.deleted),
                ),
            )
            applied_backups.append(b.id)

        for a in payload.attachments:
            if len(a.encrypted_data_b64) > config.MAX_ATTACHMENT_B64_LEN:
                raise HTTPException(
                    status_code=status.HTTP_413_REQUEST_ENTITY_TOO_LARGE,
                    detail=f"Attachment {a.id} exceeds the {config.MAX_ATTACHMENT_B64_LEN}-byte base64 limit",
                )
            seq = db.next_sync_seq(conn)
            conn.execute(
                """
                INSERT INTO attachments (owner_id, vault_id, id, note_id, mime_type, encrypted_file_name, encrypted_data_b64, size_bytes, created_at, server_updated_at, seq, deleted)
                VALUES ('', %s, %s, %s, %s, %s, %s, 0, %s, %s, %s, %s)
                ON CONFLICT (owner_id, vault_id, id) DO UPDATE SET
                    deleted = EXCLUDED.deleted,
                    encrypted_data_b64 = CASE WHEN EXCLUDED.deleted THEN '' ELSE EXCLUDED.encrypted_data_b64 END,
                    server_updated_at = EXCLUDED.server_updated_at,
                    seq = EXCLUDED.seq
                """,
                (
                    vault_id,
                    a.id,
                    a.note_id,
                    a.mime_type,
                    a.encrypted_file_name,
                    "" if a.deleted else a.encrypted_data_b64,
                    a.created_at,
                    now_ms,
                    seq,
                    bool(a.deleted),
                ),
            )
            applied_attachments.append(a.id)

    if applied_folders or applied_notes or applied_backups or applied_attachments:
        try:
            push_service.notify_vault_changed(vault_id, owner_id="")
        except Exception:
            logger.exception("Failed to send push notification for vault_id=%s", vault_id)

    return SyncPushResponse(
        server_time=now_ms,
        applied_folders=applied_folders,
        applied_notes=applied_notes,
        applied_backups=applied_backups,
        applied_attachments=applied_attachments,
        conflicts=conflicts,
        folder_conflicts=folder_conflicts,
    )


def _validate_push_token(raw_token: str) -> str:
    token = raw_token.strip()
    if not token or len(token) > push_service.MAX_PUSH_TOKEN_LENGTH:
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail="Invalid push token",
        )
    return token


@app.post("/api/v1/push/register")
def push_register(
    payload: PushTokenRequest,
    vault_id: str = Depends(auth.verify_auth),
):
    token = _validate_push_token(payload.token)
    with db.get_conn() as conn:
        db.upsert_push_token(conn, "", vault_id, token)
    return {"status": "ok"}


@app.post("/api/v1/push/unregister")
def push_unregister(
    payload: PushTokenRequest,
    vault_id: str = Depends(auth.verify_auth),
):
    token = _validate_push_token(payload.token)
    with db.get_conn() as conn:
        db.delete_push_token(conn, "", vault_id, token)
    return {"status": "ok"}
