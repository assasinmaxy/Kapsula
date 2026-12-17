import html
import os
import re
import sqlite3
import tempfile
import threading
import time
from contextlib import contextmanager
from typing import List, Optional

from fastapi import Depends, FastAPI, Header, HTTPException, Query, Request, status
from fastapi.responses import FileResponse, HTMLResponse
from pydantic import BaseModel, Field

DB_PATH = os.environ.get("KAPSULA_DB_PATH", "/data/kapsula.db")
SNAPSHOTS_DIR = os.environ.get(
    "KAPSULA_SNAPSHOTS_DIR",
    os.path.join(os.path.dirname(DB_PATH), "snapshots"),
)
SERVER_TOKEN = os.environ.get("KAPSULA_SERVER_TOKEN", "").strip()
WRITE_LOCK = threading.Lock()
VAULT_ID_RE = re.compile(r"^[A-Za-z0-9_-]{16,128}$")

# Payload limits (bytes). Snapshots are OpenSSL-encrypted vault exports;
# attachments travel base64-encoded inside push payloads. Overridable via env
# so deployments (and tests) can tune them.
MAX_SNAPSHOT_BYTES = int(os.environ.get("KAPSULA_MAX_SNAPSHOT_BYTES", str(64 * 1024 * 1024)))
MAX_PUSH_BODY_BYTES = int(os.environ.get("KAPSULA_MAX_PUSH_BODY_BYTES", str(96 * 1024 * 1024)))
MAX_ATTACHMENT_B64_LEN = int(os.environ.get("KAPSULA_MAX_ATTACHMENT_B64_LEN", str(32 * 1024 * 1024)))

app = FastAPI(title="Kapsula Sync Server", version="1.1.1")


def init_db() -> None:
    os.makedirs(os.path.dirname(DB_PATH), exist_ok=True)
    os.makedirs(SNAPSHOTS_DIR, exist_ok=True)
    with sqlite3.connect(DB_PATH) as conn:
        conn.execute("PRAGMA journal_mode=WAL;")
        conn.execute("PRAGMA foreign_keys=ON;")
        conn.execute(
            """
            CREATE TABLE IF NOT EXISTS folders (
                vault_id TEXT NOT NULL,
                id TEXT NOT NULL,
                parent_id TEXT,
                encrypted_name TEXT NOT NULL,
                depth INTEGER NOT NULL DEFAULT 0,
                created_at INTEGER NOT NULL,
                updated_at INTEGER NOT NULL,
                server_updated_at INTEGER NOT NULL,
                deleted INTEGER NOT NULL DEFAULT 0,
                version INTEGER NOT NULL DEFAULT 1,
                PRIMARY KEY (vault_id, id)
            );
            """
        )
        conn.execute(
            """
            CREATE INDEX IF NOT EXISTS idx_folders_sync
            ON folders (vault_id, server_updated_at);
            """
        )
        conn.execute(
            """
            CREATE TABLE IF NOT EXISTS notes (
                vault_id TEXT NOT NULL,
                id TEXT NOT NULL,
                folder_id TEXT,
                encrypted_title TEXT NOT NULL,
                encrypted_content TEXT NOT NULL,
                created_at INTEGER NOT NULL,
                updated_at INTEGER NOT NULL,
                server_updated_at INTEGER NOT NULL,
                deleted INTEGER NOT NULL DEFAULT 0,
                version INTEGER NOT NULL DEFAULT 1,
                PRIMARY KEY (vault_id, id)
            );
            """
        )
        conn.execute(
            """
            CREATE INDEX IF NOT EXISTS idx_notes_sync
            ON notes (vault_id, server_updated_at);
            """
        )
        conn.execute(
            """
            CREATE TABLE IF NOT EXISTS note_backups (
                vault_id TEXT NOT NULL,
                id TEXT NOT NULL,
                note_id TEXT NOT NULL,
                encrypted_title TEXT NOT NULL,
                encrypted_content TEXT NOT NULL,
                created_at INTEGER NOT NULL,
                server_updated_at INTEGER NOT NULL,
                deleted INTEGER NOT NULL DEFAULT 0,
                PRIMARY KEY (vault_id, id)
            );
            """
        )
        conn.execute(
            """
            CREATE INDEX IF NOT EXISTS idx_backups_sync
            ON note_backups (vault_id, server_updated_at);
            """
        )
        conn.execute(
            """
            CREATE TABLE IF NOT EXISTS attachments (
                vault_id TEXT NOT NULL,
                id TEXT NOT NULL,
                note_id TEXT NOT NULL,
                mime_type TEXT NOT NULL,
                encrypted_file_name TEXT NOT NULL,
                encrypted_data_b64 TEXT NOT NULL,
                created_at INTEGER NOT NULL,
                server_updated_at INTEGER NOT NULL,
                deleted INTEGER NOT NULL DEFAULT 0,
                PRIMARY KEY (vault_id, id)
            );
            """
        )
        conn.execute(
            """
            CREATE INDEX IF NOT EXISTS idx_attachments_sync
            ON attachments (vault_id, server_updated_at);
            """
        )
        conn.execute(
            """
            CREATE TABLE IF NOT EXISTS server_meta (
                key TEXT PRIMARY KEY,
                value INTEGER NOT NULL
            );
            """
        )
        # Seed the monotonic clock from any existing rows so new writes always
        # sort strictly after previously served data.
        existing = conn.execute(
            "SELECT value FROM server_meta WHERE key = 'server_clock'"
        ).fetchone()
        if existing is None:
            max_seen = 0
            for table in ("folders", "notes", "note_backups", "attachments"):
                row = conn.execute(
                    f"SELECT COALESCE(MAX(server_updated_at), 0) AS m FROM {table}"
                ).fetchone()
                max_seen = max(max_seen, row[0] if row else 0)
            conn.execute(
                "INSERT INTO server_meta (key, value) VALUES ('server_clock', ?)",
                (max_seen,),
            )
        conn.commit()


@contextmanager
def get_db(write: bool = False):
    conn = sqlite3.connect(DB_PATH, timeout=30.0, isolation_level=None if write else "")
    conn.row_factory = sqlite3.Row
    try:
        if write:
            conn.execute("BEGIN IMMEDIATE")
        yield conn
        if write:
            conn.execute("COMMIT")
    except Exception:
        if write:
            try:
                conn.execute("ROLLBACK")
            except sqlite3.Error:
                pass
        raise
    finally:
        conn.close()


@app.on_event("startup")
def on_startup() -> None:
    init_db()


def next_server_ms(conn) -> int:
    """Strictly monotonic millisecond timestamp shared by all writes.

    Two writes in the same millisecond would otherwise collide on
    `server_updated_at`, and a pull cursor could skip one of them.
    """
    now_ms = int(time.time() * 1000)
    row = conn.execute(
        "SELECT value FROM server_meta WHERE key = 'server_clock'"
    ).fetchone()
    last = row["value"] if row else 0
    nxt = now_ms if now_ms > last else last + 1
    conn.execute(
        "INSERT INTO server_meta (key, value) VALUES ('server_clock', ?) "
        "ON CONFLICT(key) DO UPDATE SET value = excluded.value",
        (nxt,),
    )
    return nxt


def sanitize_vault_id(raw_vault_id: Optional[str]) -> str:
    if not raw_vault_id:
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail="Missing or invalid X-Vault-Id header",
        )
    cleaned = raw_vault_id.strip()
    if not VAULT_ID_RE.match(cleaned):
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail="Missing or invalid X-Vault-Id header",
        )
    return cleaned


def verify_auth(
    authorization: Optional[str] = Header(default=None),
    x_vault_id: Optional[str] = Header(default=None),
) -> str:
    if SERVER_TOKEN:
        if not authorization or not authorization.startswith("Bearer "):
            raise HTTPException(
                status_code=status.HTTP_401_UNAUTHORIZED,
                detail="Missing Bearer token",
            )
        token = authorization.removeprefix("Bearer ").strip()
        if token != SERVER_TOKEN:
            raise HTTPException(
                status_code=status.HTTP_403_FORBIDDEN,
                detail="Invalid server token",
            )
    return sanitize_vault_id(x_vault_id)


def verify_auth_optional(
    authorization: Optional[str] = Header(default=None),
) -> None:
    """Guards download/index pages: when a server token is configured, the
    same Bearer credential is required; with no token the endpoints stay
    public for self-hosted installs that opted out of authentication."""
    if not SERVER_TOKEN:
        return
    if not authorization or not authorization.startswith("Bearer "):
        raise HTTPException(
            status_code=status.HTTP_401_UNAUTHORIZED,
            detail="Missing Bearer token",
        )
    token = authorization.removeprefix("Bearer ").strip()
    if token != SERVER_TOKEN:
        raise HTTPException(
            status_code=status.HTTP_403_FORBIDDEN,
            detail="Invalid server token",
        )


def snapshot_path(vault_id: str) -> str:
    safe_id = sanitize_vault_id(vault_id)
    return os.path.join(SNAPSHOTS_DIR, f"{safe_id}.enc")


class FolderItem(BaseModel):
    id: str
    parent_id: Optional[str] = None
    encrypted_name: str
    depth: int = Field(ge=0, le=100)
    created_at: int
    updated_at: int
    deleted: bool = False
    version: int = 1
    base_version: Optional[int] = None


class NoteItem(BaseModel):
    id: str
    folder_id: Optional[str] = None
    encrypted_title: str
    encrypted_content: str
    created_at: int
    updated_at: int
    deleted: bool = False
    version: int = 1
    base_version: Optional[int] = None


class BackupItem(BaseModel):
    id: str
    note_id: str
    encrypted_title: str
    encrypted_content: str
    created_at: int
    deleted: bool = False


class AttachmentItem(BaseModel):
    id: str
    note_id: str
    mime_type: str
    encrypted_file_name: str
    encrypted_data_b64: str = ""
    created_at: int
    deleted: bool = False


class SyncPullResponse(BaseModel):
    server_time: int
    sync_cursor: int
    folders: List[FolderItem]
    notes: List[NoteItem]
    backups: List[BackupItem]
    attachments: List[AttachmentItem] = Field(default_factory=list)


class SyncPushRequest(BaseModel):
    folders: List[FolderItem] = Field(default_factory=list)
    notes: List[NoteItem] = Field(default_factory=list)
    backups: List[BackupItem] = Field(default_factory=list)
    attachments: List[AttachmentItem] = Field(default_factory=list)


class NoteConflict(BaseModel):
    note_id: str
    server_note: NoteItem


class FolderConflict(BaseModel):
    folder_id: str
    server_folder: FolderItem


class SyncPushResponse(BaseModel):
    server_time: int
    applied_folders: List[dict]
    applied_notes: List[dict]
    applied_backups: List[str]
    applied_attachments: List[str] = Field(default_factory=list)
    conflicts: List[NoteConflict]
    folder_conflicts: List[FolderConflict] = Field(default_factory=list)


@app.get("/health")
def health():
    return {"status": "ok", "service": "kapsula-server", "version": "1.1.1"}


@app.get("/", response_class=HTMLResponse)
def index_page(_: None = Depends(verify_auth_optional)):
    """Simple zero-knowledge download page so server owners can easily download the encrypted DB."""
    os.makedirs(SNAPSHOTS_DIR, exist_ok=True)
    snapshots = sorted(
        f for f in os.listdir(SNAPSHOTS_DIR) if f.endswith(".enc") and os.path.isfile(os.path.join(SNAPSHOTS_DIR, f))
    )
    rows = []
    for fname in snapshots:
        fpath = os.path.join(SNAPSHOTS_DIR, fname)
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
        if os.path.isfile(DB_PATH)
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
  <p>Step 1 — decrypt your master key from <code>kapsula-key.enc.txt</code>:</p>
  <pre>KEY=$(grep '^U2FsdGVkX1' kapsula-key.enc.txt | base64 -d | openssl enc -d -aes-256-cbc -pbkdf2 -iter 600000 -md sha256)</pre>
  <p>Step 2 — decrypt both layers of the vault archive:</p>
  <pre>openssl enc -d -aes-256-cbc -pbkdf2 -iter 600000 -md sha256 -in kapsula-vault.enc | \
  openssl enc -d -aes-256-cbc -pbkdf2 -iter 600000 -md sha256 -pass pass:"$KEY" -out kapsula-vault.json</pre>
</body>
</html>"""
    return HTMLResponse(content=page)


@app.get("/download/kapsula.db")
def download_raw_db(_: None = Depends(verify_auth_optional)):
    if not os.path.isfile(DB_PATH):
        raise HTTPException(status_code=404, detail="Database file not found")
    # Create a consistent snapshot copy via sqlite backup API so WAL state is included safely
    tmp = tempfile.NamedTemporaryFile(prefix="kapsula_export_", suffix=".db", delete=False)
    tmp_path = tmp.name
    tmp.close()
    try:
        with sqlite3.connect(DB_PATH) as src, sqlite3.connect(tmp_path) as dst:
            src.backup(dst)
        with open(tmp_path, "rb") as f:
            data = f.read()
    finally:
        try:
            os.remove(tmp_path)
        except OSError:
            pass
    from fastapi.responses import Response

    return Response(
        content=data,
        media_type="application/x-sqlite3",
        headers={"Content-Disposition": 'attachment; filename="kapsula.db"'},
    )


@app.get("/download/snapshots/{filename}")
def download_snapshot_by_name(filename: str, _: None = Depends(verify_auth_optional)):
    if not filename.endswith(".enc"):
        raise HTTPException(status_code=400, detail="Invalid snapshot name")
    vault_id = filename[:-4]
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
    vault_id: str = Depends(verify_auth),
):
    content_length = request.headers.get("content-length")
    if content_length and int(content_length) > MAX_SNAPSHOT_BYTES:
        raise HTTPException(
            status_code=status.HTTP_413_REQUEST_ENTITY_TOO_LARGE,
            detail=f"Snapshot exceeds the {MAX_SNAPSHOT_BYTES}-byte limit",
        )
    body = await request.body()
    if len(body) > MAX_SNAPSHOT_BYTES:
        raise HTTPException(
            status_code=status.HTTP_413_REQUEST_ENTITY_TOO_LARGE,
            detail=f"Snapshot exceeds the {MAX_SNAPSHOT_BYTES}-byte limit",
        )
    if len(body) < 16 or body[:8] != b"Salted__":
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail="Snapshot must be an OpenSSL Salted__ encrypted payload",
        )
    target = snapshot_path(vault_id)
    os.makedirs(SNAPSHOTS_DIR, exist_ok=True)
    tmp_path = f"{target}.tmp.{os.getpid()}.{threading.get_ident()}"
    with WRITE_LOCK:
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
def download_vault_snapshot(vault_id: str = Depends(verify_auth)):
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
    since: int = Query(default=0, ge=0),
    vault_id: str = Depends(verify_auth),
):
    now_ms = int(time.time() * 1000)
    # Holding WRITE_LOCK makes the read and the cursor watermark a single
    # consistent snapshot: every row with server_updated_at <= sync_cursor is
    # in this response, and later writes get strictly larger stamps.
    with WRITE_LOCK, get_db() as conn:
        folders_rows = conn.execute(
            """
            SELECT id, parent_id, encrypted_name, depth, created_at, updated_at, deleted, version
            FROM folders
            WHERE vault_id = ? AND server_updated_at > ?
            ORDER BY depth ASC, updated_at ASC
            """,
            (vault_id, since),
        ).fetchall()

        notes_rows = conn.execute(
            """
            SELECT id, folder_id, encrypted_title, encrypted_content, created_at, updated_at, deleted, version
            FROM notes
            WHERE vault_id = ? AND server_updated_at > ?
            ORDER BY updated_at ASC
            """,
            (vault_id, since),
        ).fetchall()

        backups_rows = conn.execute(
            """
            SELECT id, note_id, encrypted_title, encrypted_content, created_at, deleted
            FROM note_backups
            WHERE vault_id = ? AND server_updated_at > ?
            ORDER BY created_at ASC
            """,
            (vault_id, since),
        ).fetchall()

        attachments_rows = conn.execute(
            """
            SELECT id, note_id, mime_type, encrypted_file_name, encrypted_data_b64, created_at, deleted
            FROM attachments
            WHERE vault_id = ? AND server_updated_at > ?
            ORDER BY created_at ASC
            """,
            (vault_id, since),
        ).fetchall()

        clock_row = conn.execute(
            "SELECT value FROM server_meta WHERE key = 'server_clock'"
        ).fetchone()
        # Every row returned above has server_updated_at <= clock, and the next
        # write always gets last+1 or later, so the clock is a safe cursor.
        sync_cursor = clock_row["value"] if clock_row else 0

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
    vault_id: str = Depends(verify_auth),
):
    content_length = request.headers.get("content-length")
    if content_length and int(content_length) > MAX_PUSH_BODY_BYTES:
        raise HTTPException(
            status_code=status.HTTP_413_REQUEST_ENTITY_TOO_LARGE,
            detail=f"Push payload exceeds the {MAX_PUSH_BODY_BYTES}-byte limit",
        )
    applied_folders = []
    applied_notes = []
    applied_backups = []
    applied_attachments = []
    conflicts = []
    folder_conflicts = []

    with WRITE_LOCK, get_db(write=True) as conn:
        now_ms = next_server_ms(conn)
        for f in payload.folders:
            existing = conn.execute(
                "SELECT id, parent_id, encrypted_name, depth, created_at, updated_at, deleted, version FROM folders WHERE vault_id = ? AND id = ?",
                (vault_id, f.id),
            ).fetchone()
            if existing is None:
                new_ver = 1
                conn.execute(
                    """
                    INSERT INTO folders (vault_id, id, parent_id, encrypted_name, depth, created_at, updated_at, server_updated_at, deleted, version)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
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
                        int(f.deleted),
                        new_ver,
                    ),
                )
                applied_folders.append({"id": f.id, "version": new_ver})
            else:
                if f.base_version == existing["version"]:
                    new_ver = existing["version"] + 1
                    conn.execute(
                        """
                        UPDATE folders
                        SET parent_id = ?, encrypted_name = ?, depth = ?, updated_at = ?, server_updated_at = ?, deleted = ?, version = ?
                        WHERE vault_id = ? AND id = ?
                        """,
                        (
                            f.parent_id,
                            f.encrypted_name,
                            f.depth,
                            f.updated_at,
                            now_ms,
                            int(f.deleted),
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
                FROM notes WHERE vault_id = ? AND id = ?
                """,
                (vault_id, n.id),
            ).fetchone()

            if existing is None:
                new_ver = 1
                conn.execute(
                    """
                    INSERT INTO notes (vault_id, id, folder_id, encrypted_title, encrypted_content, created_at, updated_at, server_updated_at, deleted, version)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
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
                        int(n.deleted),
                        new_ver,
                    ),
                )
                applied_notes.append({"id": n.id, "version": new_ver})
            else:
                if n.base_version == existing["version"]:
                    new_ver = existing["version"] + 1
                    conn.execute(
                        """
                        UPDATE notes
                        SET folder_id = ?, encrypted_title = ?, encrypted_content = ?, updated_at = ?, server_updated_at = ?, deleted = ?, version = ?
                        WHERE vault_id = ? AND id = ?
                        """,
                        (
                            n.folder_id,
                            n.encrypted_title,
                            n.encrypted_content,
                            n.updated_at,
                            now_ms,
                            int(n.deleted),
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
            conn.execute(
                """
                INSERT INTO note_backups (vault_id, id, note_id, encrypted_title, encrypted_content, created_at, server_updated_at, deleted)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT(vault_id, id) DO UPDATE SET
                    deleted = excluded.deleted,
                    server_updated_at = excluded.server_updated_at
                """,
                (
                    vault_id,
                    b.id,
                    b.note_id,
                    b.encrypted_title,
                    b.encrypted_content,
                    b.created_at,
                    now_ms,
                    int(b.deleted),
                ),
            )
            applied_backups.append(b.id)

        for a in payload.attachments:
            if len(a.encrypted_data_b64) > MAX_ATTACHMENT_B64_LEN:
                raise HTTPException(
                    status_code=status.HTTP_413_REQUEST_ENTITY_TOO_LARGE,
                    detail=f"Attachment {a.id} exceeds the {MAX_ATTACHMENT_B64_LEN}-byte base64 limit",
                )
            conn.execute(
                """
                INSERT INTO attachments (vault_id, id, note_id, mime_type, encrypted_file_name, encrypted_data_b64, created_at, server_updated_at, deleted)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT(vault_id, id) DO UPDATE SET
                    deleted = excluded.deleted,
                    encrypted_data_b64 = CASE WHEN excluded.deleted = 1 THEN '' ELSE excluded.encrypted_data_b64 END,
                    server_updated_at = excluded.server_updated_at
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
                    int(a.deleted),
                ),
            )
            applied_attachments.append(a.id)

    return SyncPushResponse(
        server_time=now_ms,
        applied_folders=applied_folders,
        applied_notes=applied_notes,
        applied_backups=applied_backups,
        applied_attachments=applied_attachments,
        conflicts=conflicts,
        folder_conflicts=folder_conflicts,
    )
