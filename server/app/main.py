import os
import sqlite3
import threading
import time
from contextlib import contextmanager
from typing import List, Optional

from fastapi import Depends, FastAPI, Header, HTTPException, Query, status
from pydantic import BaseModel, Field

DB_PATH = os.environ.get("KAPSULA_DB_PATH", "/data/kapsula.db")
SERVER_TOKEN = os.environ.get("KAPSULA_SERVER_TOKEN", "").strip()
WRITE_LOCK = threading.Lock()

app = FastAPI(title="Kapsula Sync Server", version="1.0.0")


def init_db() -> None:
    os.makedirs(os.path.dirname(DB_PATH), exist_ok=True)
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
    if not x_vault_id or len(x_vault_id.strip()) < 16:
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail="Missing or invalid X-Vault-Id header",
        )
    return x_vault_id.strip()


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


class SyncPullResponse(BaseModel):
    server_time: int
    folders: List[FolderItem]
    notes: List[NoteItem]
    backups: List[BackupItem]


class SyncPushRequest(BaseModel):
    folders: List[FolderItem] = Field(default_factory=list)
    notes: List[NoteItem] = Field(default_factory=list)
    backups: List[BackupItem] = Field(default_factory=list)


class NoteConflict(BaseModel):
    note_id: str
    server_note: NoteItem


class SyncPushResponse(BaseModel):
    server_time: int
    applied_folders: List[dict]
    applied_notes: List[dict]
    applied_backups: List[str]
    conflicts: List[NoteConflict]


@app.get("/health")
def health():
    return {"status": "ok", "service": "kapsula-server"}


@app.get("/api/v1/sync", response_model=SyncPullResponse)
def sync_pull(
    since: int = Query(default=0, ge=0),
    vault_id: str = Depends(verify_auth),
):
    now_ms = int(time.time() * 1000)
    with get_db() as conn:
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

    return SyncPullResponse(
        server_time=now_ms,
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
    )


@app.post("/api/v1/sync/push", response_model=SyncPushResponse)
def sync_push(
    payload: SyncPushRequest,
    vault_id: str = Depends(verify_auth),
):
    now_ms = int(time.time() * 1000)
    applied_folders = []
    applied_notes = []
    applied_backups = []
    conflicts = []

    with WRITE_LOCK, get_db(write=True) as conn:
        for f in payload.folders:
            existing = conn.execute(
                "SELECT version, updated_at FROM folders WHERE vault_id = ? AND id = ?",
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
                if f.updated_at >= existing["updated_at"] or f.base_version == existing["version"]:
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

    return SyncPushResponse(
        server_time=now_ms,
        applied_folders=applied_folders,
        applied_notes=applied_notes,
        applied_backups=applied_backups,
        conflicts=conflicts,
    )
