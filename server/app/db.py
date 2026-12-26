import os
import time
import uuid
from contextlib import contextmanager
from typing import Any, Dict, List, Optional

import psycopg
from fastapi import HTTPException, status
from psycopg.rows import dict_row

from . import config


def get_database_url() -> str:
    return os.environ.get("KAPSULA_DATABASE_URL", config.DATABASE_URL).strip()


@contextmanager
def get_conn(autocommit: bool = False):
    conn = psycopg.connect(get_database_url(), row_factory=dict_row, autocommit=autocommit)
    try:
        yield conn
        if not autocommit:
            conn.commit()
    except Exception:
        if not autocommit:
            try:
                conn.rollback()
            except Exception:
                pass
        raise
    finally:
        conn.close()


def init_db() -> None:
    os.makedirs(config.SNAPSHOTS_DIR, exist_ok=True)
    with get_conn() as conn:
        conn.execute("CREATE SEQUENCE IF NOT EXISTS sync_seq AS BIGINT START 1;")

        conn.execute(
            f"""
            CREATE TABLE IF NOT EXISTS users (
                id TEXT PRIMARY KEY,
                email TEXT UNIQUE NOT NULL,
                password_hash TEXT NOT NULL,
                email_verified BOOLEAN NOT NULL DEFAULT FALSE,
                plan TEXT NOT NULL DEFAULT 'free',
                subscription_expires_at BIGINT NULL,
                storage_limit_bytes BIGINT NOT NULL DEFAULT {config.DEFAULT_STORAGE_LIMIT_BYTES},
                blocked BOOLEAN NOT NULL DEFAULT FALSE,
                vault_id TEXT NULL,
                created_at BIGINT NOT NULL
            );
            """
        )

        conn.execute(
            """
            CREATE TABLE IF NOT EXISTS devices (
                id TEXT PRIMARY KEY,
                user_id TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
                name TEXT NOT NULL DEFAULT '',
                token_hash TEXT UNIQUE NOT NULL,
                created_at BIGINT NOT NULL,
                last_seen_at BIGINT NOT NULL,
                revoked_at BIGINT NULL
            );
            """
        )
        conn.execute(
            "CREATE INDEX IF NOT EXISTS idx_devices_user ON devices (user_id);"
        )

        conn.execute(
            """
            CREATE TABLE IF NOT EXISTS login_codes (
                id BIGSERIAL PRIMARY KEY,
                email TEXT NOT NULL,
                purpose TEXT NOT NULL,
                code_hash TEXT NOT NULL,
                created_at BIGINT NOT NULL,
                expires_at BIGINT NOT NULL,
                used_at BIGINT NULL
            );
            """
        )
        conn.execute(
            "CREATE INDEX IF NOT EXISTS idx_login_codes_email_purpose ON login_codes (email, purpose, created_at DESC);"
        )

        conn.execute(
            """
            CREATE TABLE IF NOT EXISTS rate_limits (
                key TEXT PRIMARY KEY,
                window_start BIGINT NOT NULL,
                count INTEGER NOT NULL
            );
            """
        )

        conn.execute(
            """
            CREATE TABLE IF NOT EXISTS folders (
                owner_id TEXT NOT NULL DEFAULT '',
                vault_id TEXT NOT NULL,
                id TEXT NOT NULL,
                parent_id TEXT,
                encrypted_name TEXT NOT NULL,
                depth INTEGER NOT NULL DEFAULT 0,
                created_at BIGINT NOT NULL,
                updated_at BIGINT NOT NULL,
                server_updated_at BIGINT NOT NULL,
                seq BIGINT NOT NULL DEFAULT 0,
                deleted BOOLEAN NOT NULL DEFAULT FALSE,
                version INTEGER NOT NULL DEFAULT 1,
                PRIMARY KEY (owner_id, vault_id, id)
            );
            """
        )
        conn.execute(
            "CREATE INDEX IF NOT EXISTS idx_folders_owner_seq ON folders (owner_id, seq);"
        )
        conn.execute(
            "CREATE INDEX IF NOT EXISTS idx_folders_v1_sync ON folders (vault_id, server_updated_at) WHERE owner_id = '';"
        )

        conn.execute(
            """
            CREATE TABLE IF NOT EXISTS notes (
                owner_id TEXT NOT NULL DEFAULT '',
                vault_id TEXT NOT NULL,
                id TEXT NOT NULL,
                folder_id TEXT,
                encrypted_title TEXT NOT NULL,
                encrypted_content TEXT NOT NULL,
                created_at BIGINT NOT NULL,
                updated_at BIGINT NOT NULL,
                server_updated_at BIGINT NOT NULL,
                seq BIGINT NOT NULL DEFAULT 0,
                deleted BOOLEAN NOT NULL DEFAULT FALSE,
                version INTEGER NOT NULL DEFAULT 1,
                PRIMARY KEY (owner_id, vault_id, id)
            );
            """
        )
        conn.execute(
            "CREATE INDEX IF NOT EXISTS idx_notes_owner_seq ON notes (owner_id, seq);"
        )
        conn.execute(
            "CREATE INDEX IF NOT EXISTS idx_notes_v1_sync ON notes (vault_id, server_updated_at) WHERE owner_id = '';"
        )

        conn.execute(
            """
            CREATE TABLE IF NOT EXISTS note_backups (
                owner_id TEXT NOT NULL DEFAULT '',
                vault_id TEXT NOT NULL,
                id TEXT NOT NULL,
                note_id TEXT NOT NULL,
                encrypted_title TEXT NOT NULL,
                encrypted_content TEXT NOT NULL,
                created_at BIGINT NOT NULL,
                server_updated_at BIGINT NOT NULL,
                seq BIGINT NOT NULL DEFAULT 0,
                deleted BOOLEAN NOT NULL DEFAULT FALSE,
                PRIMARY KEY (owner_id, vault_id, id)
            );
            """
        )
        conn.execute(
            "CREATE INDEX IF NOT EXISTS idx_backups_owner_seq ON note_backups (owner_id, seq);"
        )
        conn.execute(
            "CREATE INDEX IF NOT EXISTS idx_backups_v1_sync ON note_backups (vault_id, server_updated_at) WHERE owner_id = '';"
        )

        conn.execute(
            """
            CREATE TABLE IF NOT EXISTS attachments (
                owner_id TEXT NOT NULL DEFAULT '',
                vault_id TEXT NOT NULL,
                id TEXT NOT NULL,
                note_id TEXT NOT NULL,
                mime_type TEXT NOT NULL,
                encrypted_file_name TEXT NOT NULL,
                encrypted_data_b64 TEXT NOT NULL DEFAULT '',
                size_bytes BIGINT NOT NULL DEFAULT 0,
                created_at BIGINT NOT NULL,
                server_updated_at BIGINT NOT NULL,
                seq BIGINT NOT NULL DEFAULT 0,
                deleted BOOLEAN NOT NULL DEFAULT FALSE,
                PRIMARY KEY (owner_id, vault_id, id)
            );
            """
        )
        conn.execute(
            "CREATE INDEX IF NOT EXISTS idx_attachments_owner_seq ON attachments (owner_id, seq);"
        )
        conn.execute(
            "CREATE INDEX IF NOT EXISTS idx_attachments_v1_sync ON attachments (vault_id, server_updated_at) WHERE owner_id = '';"
        )

        conn.execute(
            """
            CREATE TABLE IF NOT EXISTS attachment_bodies (
                owner_id TEXT NOT NULL DEFAULT '',
                vault_id TEXT NOT NULL,
                id TEXT NOT NULL,
                body BYTEA NOT NULL,
                PRIMARY KEY (owner_id, vault_id, id),
                FOREIGN KEY (owner_id, vault_id, id)
                    REFERENCES attachments (owner_id, vault_id, id)
                    ON DELETE CASCADE
            );
            """
        )

        conn.execute(
            """
            CREATE TABLE IF NOT EXISTS push_tokens (
                id TEXT PRIMARY KEY,
                owner_id TEXT NOT NULL DEFAULT '',
                vault_id TEXT NOT NULL DEFAULT '',
                token TEXT NOT NULL,
                platform TEXT NOT NULL DEFAULT 'android',
                created_at BIGINT NOT NULL,
                updated_at BIGINT NOT NULL,
                UNIQUE (owner_id, vault_id, token)
            );
            """
        )
        conn.execute(
            "CREATE INDEX IF NOT EXISTS idx_push_tokens_owner_vault ON push_tokens (owner_id, vault_id);"
        )

        conn.execute(
            """
            CREATE TABLE IF NOT EXISTS server_meta (
                key TEXT PRIMARY KEY,
                value BIGINT NOT NULL
            );
            """
        )
        existing = conn.execute(
            "SELECT value FROM server_meta WHERE key = 'server_clock'"
        ).fetchone()
        if existing is None:
            max_seen = 0
            for table in ("folders", "notes", "note_backups", "attachments"):
                row = conn.execute(
                    f"SELECT COALESCE(MAX(server_updated_at), 0) AS m FROM {table} WHERE owner_id = ''"
                ).fetchone()
                if row and row["m"]:
                    max_seen = max(max_seen, int(row["m"]))
            conn.execute(
                "INSERT INTO server_meta (key, value) VALUES ('server_clock', %s) ON CONFLICT (key) DO NOTHING",
                (max_seen,),
            )


def acquire_owner_lock(conn, owner_id: str, vault_id: str = "") -> None:
    lock_key = f"kapsula:{owner_id}:{vault_id}" if owner_id == "" else f"kapsula:user:{owner_id}"
    conn.execute("SELECT pg_advisory_xact_lock(hashtext(%s))", (lock_key,))


def next_sync_seq(conn) -> int:
    row = conn.execute("SELECT nextval('sync_seq') AS seq").fetchone()
    return int(row["seq"])


def next_server_ms(conn) -> int:
    now_ms = int(time.time() * 1000)
    row = conn.execute(
        "SELECT value FROM server_meta WHERE key = 'server_clock' FOR UPDATE"
    ).fetchone()
    last = int(row["value"]) if row else 0
    nxt = now_ms if now_ms > last else last + 1
    conn.execute(
        """
        INSERT INTO server_meta (key, value) VALUES ('server_clock', %s)
        ON CONFLICT (key) DO UPDATE SET value = EXCLUDED.value
        """,
        (nxt,),
    )
    return nxt


_AUTH_PRUNE_INTERVAL_SECONDS = 300
_last_auth_prune_s: int = 0


def prune_expired_auth_tables(conn, now_ms: Optional[int] = None) -> None:
    """Delete expired/used login_codes and stale rate_limits rows older than 24h."""
    if now_ms is None:
        now_ms = int(time.time() * 1000)
    cutoff_ms = now_ms - 24 * 60 * 60 * 1000
    cutoff_s = (now_ms // 1000) - 24 * 60 * 60
    conn.execute(
        """
        DELETE FROM login_codes
        WHERE (expires_at < %s) OR (used_at IS NOT NULL AND used_at < %s)
        """,
        (cutoff_ms, cutoff_ms),
    )
    conn.execute(
        "DELETE FROM rate_limits WHERE window_start < %s",
        (cutoff_s,),
    )


def check_rate_limit(conn, key: str, max_count: int, window_seconds: int) -> None:
    global _last_auth_prune_s
    now_s = int(time.time())
    if now_s - _last_auth_prune_s >= _AUTH_PRUNE_INTERVAL_SECONDS:
        _last_auth_prune_s = now_s
        try:
            prune_expired_auth_tables(conn, now_ms=now_s * 1000)
        except Exception:
            pass
    row = conn.execute(
        """
        INSERT INTO rate_limits (key, window_start, count)
        VALUES (%s, %s, 1)
        ON CONFLICT (key) DO UPDATE SET
            window_start = CASE
                WHEN rate_limits.window_start + %s <= %s THEN %s
                ELSE rate_limits.window_start
            END,
            count = CASE
                WHEN rate_limits.window_start + %s <= %s THEN 1
                ELSE rate_limits.count + 1
            END
        RETURNING count
        """,
        (key, now_s, window_seconds, now_s, now_s, window_seconds, now_s),
    ).fetchone()
    if row and int(row["count"]) > max_count:
        raise HTTPException(
            status_code=status.HTTP_429_TOO_MANY_REQUESTS,
            detail={"code": "rate_limit_exceeded", "message": "Too many requests, please try again later"},
        )


def compute_storage_used_bytes(conn, owner_id: str) -> int:
    row = conn.execute(
        """
        SELECT
            COALESCE((SELECT SUM(octet_length(encrypted_title) + octet_length(encrypted_content))
                      FROM notes WHERE owner_id = %s AND NOT deleted), 0)
            + COALESCE((SELECT SUM(octet_length(encrypted_title) + octet_length(encrypted_content))
                        FROM note_backups WHERE owner_id = %s AND NOT deleted), 0)
            + COALESCE((SELECT SUM(size_bytes)
                        FROM attachments WHERE owner_id = %s AND NOT deleted), 0)
            AS used_bytes
        """,
        (owner_id, owner_id, owner_id),
    ).fetchone()
    return int(row["used_bytes"]) if row else 0


def create_user(
    conn,
    email: str,
    password_hash: str,
    email_verified: bool = False,
    plan: str = "free",
    storage_limit_bytes: Optional[int] = None,
    subscription_expires_at: Optional[int] = None,
) -> Dict[str, Any]:
    user_id = str(uuid.uuid4())
    now_ms = int(time.time() * 1000)
    limit = storage_limit_bytes if storage_limit_bytes is not None else config.DEFAULT_STORAGE_LIMIT_BYTES
    row = conn.execute(
        """
        INSERT INTO users (id, email, password_hash, email_verified, plan, subscription_expires_at, storage_limit_bytes, blocked, created_at)
        VALUES (%s, %s, %s, %s, %s, %s, %s, FALSE, %s)
        RETURNING *
        """,
        (user_id, email, password_hash, email_verified, plan, subscription_expires_at, limit, now_ms),
    ).fetchone()
    return dict(row)


def get_user_by_email(conn, email: str) -> Optional[Dict[str, Any]]:
    row = conn.execute("SELECT * FROM users WHERE email = %s", (email,)).fetchone()
    return dict(row) if row else None


def get_user_by_id(conn, user_id: str) -> Optional[Dict[str, Any]]:
    row = conn.execute("SELECT * FROM users WHERE id = %s", (user_id,)).fetchone()
    return dict(row) if row else None


def set_user_password(conn, email: str, password_hash: str) -> bool:
    cur = conn.execute(
        "UPDATE users SET password_hash = %s WHERE email = %s",
        (password_hash, email),
    )
    return cur.rowcount > 0


def set_user_blocked(conn, email: str, blocked: bool) -> bool:
    cur = conn.execute(
        "UPDATE users SET blocked = %s WHERE email = %s",
        (blocked, email),
    )
    return cur.rowcount > 0


def set_user_plan(
    conn,
    email: str,
    plan: Optional[str] = None,
    subscription_expires_at: Optional[int] = None,
    update_expires: bool = False,
    storage_limit_bytes: Optional[int] = None,
) -> bool:
    updates = []
    params: List[Any] = []
    if plan is not None:
        updates.append("plan = %s")
        params.append(plan)
    if update_expires:
        updates.append("subscription_expires_at = %s")
        params.append(subscription_expires_at)
    if storage_limit_bytes is not None:
        updates.append("storage_limit_bytes = %s")
        params.append(storage_limit_bytes)
    if not updates:
        return False
    params.append(email)
    cur = conn.execute(
        f"UPDATE users SET {', '.join(updates)} WHERE email = %s",
        params,
    )
    return cur.rowcount > 0


def list_users(conn) -> List[Dict[str, Any]]:
    rows = conn.execute(
        """
        SELECT
            u.id,
            u.email,
            u.email_verified,
            u.plan,
            u.subscription_expires_at,
            u.storage_limit_bytes,
            u.blocked,
            u.created_at,
            (
                COALESCE((SELECT SUM(octet_length(encrypted_title) + octet_length(encrypted_content))
                          FROM notes WHERE owner_id = u.id AND NOT deleted), 0)
                + COALESCE((SELECT SUM(octet_length(encrypted_title) + octet_length(encrypted_content))
                            FROM note_backups WHERE owner_id = u.id AND NOT deleted), 0)
                + COALESCE((SELECT SUM(size_bytes)
                            FROM attachments WHERE owner_id = u.id AND NOT deleted), 0)
            ) AS storage_used_bytes
        FROM users u
        ORDER BY u.created_at DESC
        """
    ).fetchall()
    return [dict(r) for r in rows]


def upsert_push_token(
    conn,
    owner_id: str,
    vault_id: str,
    token: str,
    platform: str = "android",
) -> str:
    now_ms = int(time.time() * 1000)
    token_id = str(uuid.uuid4())
    row = conn.execute(
        """
        INSERT INTO push_tokens (id, owner_id, vault_id, token, platform, created_at, updated_at)
        VALUES (%s, %s, %s, %s, %s, %s, %s)
        ON CONFLICT (owner_id, vault_id, token) DO UPDATE SET
            updated_at = EXCLUDED.updated_at,
            platform = EXCLUDED.platform
        RETURNING id
        """,
        (token_id, owner_id, vault_id, token, platform, now_ms, now_ms),
    ).fetchone()
    return str(row["id"])


def list_push_tokens(conn, owner_id: str, vault_id: str) -> List[str]:
    rows = conn.execute(
        """
        SELECT token FROM push_tokens
        WHERE owner_id = %s AND vault_id = %s
        ORDER BY updated_at DESC
        """,
        (owner_id, vault_id),
    ).fetchall()
    return [str(r["token"]) for r in rows]


def delete_push_token(conn, owner_id: str, vault_id: str, token: str) -> bool:
    cur = conn.execute(
        """
        DELETE FROM push_tokens
        WHERE owner_id = %s AND vault_id = %s AND token = %s
        """,
        (owner_id, vault_id, token),
    )
    return cur.rowcount > 0
