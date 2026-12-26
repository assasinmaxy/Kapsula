import hmac
import ipaddress
import logging
import os
import time
import uuid
from typing import Any, Dict, List, Optional, Tuple

from fastapi import APIRouter, Depends, Header, HTTPException, Query, Request, Response, status

from . import auth, config, db, email_service, push_service
from .models import (
    AttachmentMetaItem,
    BackupItem,
    FolderConflict,
    FolderItem,
    LoginRequest,
    NoteConflict,
    NoteItem,
    PasswordResetConfirmRequest,
    PasswordResetRequest,
    PushTokenRequest,
    RegisterRequest,
    ResendCodeRequest,
    SyncPushResponse,
    SyncV2PullResponse,
    SyncV2PushRequest,
    VerifyEmailRequest,
)

logger = logging.getLogger("kapsula.v2")

router = APIRouter(prefix="/api/v2", tags=["v2"])


def _trusted_proxy_networks() -> List[Any]:
    raw = os.environ.get("KAPSULA_TRUSTED_PROXIES", config.TRUSTED_PROXIES).strip()
    nets: List[Any] = []
    for part in raw.split(","):
        token = part.strip()
        if not token:
            continue
        try:
            nets.append(ipaddress.ip_network(token, strict=False))
        except ValueError:
            logger.warning("Ignoring invalid trusted proxy CIDR/IP: %s", token)
    return nets


def _is_trusted_proxy(ip_str: str, networks: List[Any]) -> bool:
    if not ip_str:
        return False
    try:
        addr = ipaddress.ip_address(ip_str)
    except ValueError:
        return False
    return any(addr in net for net in networks)


def _client_ip(request: Request) -> str:
    peer_ip = request.client.host if request.client else "unknown"
    forwarded = request.headers.get("x-forwarded-for")
    if not forwarded:
        return peer_ip
    networks = _trusted_proxy_networks()
    if not _is_trusted_proxy(peer_ip, networks):
        return peer_ip
    hops = [h.strip() for h in forwarded.split(",") if h.strip()]
    for hop in reversed(hops):
        if not _is_trusted_proxy(hop, networks):
            return hop
    return hops[0] if hops else peer_ip


# --- Auth & Account ---


@router.post("/auth/register", status_code=status.HTTP_201_CREATED)
def register(payload: RegisterRequest, request: Request):
    email = auth.normalize_email(payload.email)
    if len(payload.password) < 8:
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail={"code": "weak_password", "message": "Password must be at least 8 characters"},
        )

    ip = _client_ip(request)
    now_ms = int(time.time() * 1000)
    code = auth.generate_6digit_code()
    expires_at = now_ms + config.CODE_TTL_SECONDS * 1000

    with db.get_conn() as conn:
        db.check_rate_limit(conn, f"register:ip:{ip}", config.RATE_LIMIT_REGISTER, config.RATE_LIMIT_WINDOW_SECONDS)
        existing = db.get_user_by_email(conn, email)
        if existing is not None:
            raise HTTPException(
                status_code=status.HTTP_409_CONFLICT,
                detail={"code": "email_already_registered", "message": "Email is already registered"},
            )
        pw_hash = auth.hash_password(payload.password)
        db.create_user(conn, email=email, password_hash=pw_hash, email_verified=False)
        conn.execute(
            """
            INSERT INTO login_codes (email, purpose, code_hash, created_at, expires_at)
            VALUES (%s, 'verify_email', %s, %s, %s)
            """,
            (email, auth.hash_token(code), now_ms, expires_at),
        )
        # Send email inside transaction so if SMTP is unconfigured (503), user creation rolls back.
        email_service.send_code_email(email, code, "verify_email")

    return {"status": "verification_required", "email": email}


@router.post("/auth/verify-email")
def verify_email(payload: VerifyEmailRequest):
    email = auth.normalize_email(payload.email)
    now_ms = int(time.time() * 1000)
    code_hash = auth.hash_token(payload.code.strip())

    with db.get_conn() as conn:
        db.check_rate_limit(conn, f"verify:email:{email}", config.RATE_LIMIT_CODE, config.RATE_LIMIT_WINDOW_SECONDS)
        row = conn.execute(
            """
            SELECT id, code_hash, expires_at, used_at
            FROM login_codes
            WHERE email = %s AND purpose = 'verify_email'
            ORDER BY created_at DESC
            LIMIT 1
            """,
            (email,),
        ).fetchone()
        if (
            not row
            or row["used_at"] is not None
            or int(row["expires_at"]) < now_ms
            or not hmac.compare_digest(str(row["code_hash"]), code_hash)
        ):
            raise HTTPException(
                status_code=status.HTTP_400_BAD_REQUEST,
                detail={"code": "invalid_or_expired_code", "message": "Invalid or expired verification code"},
            )
        conn.execute("UPDATE login_codes SET used_at = %s WHERE id = %s", (now_ms, row["id"]))
        conn.execute("UPDATE users SET email_verified = TRUE WHERE email = %s", (email,))

    return {"status": "verified", "email": email}


@router.post("/auth/resend-code")
def resend_code(payload: ResendCodeRequest):
    email = auth.normalize_email(payload.email)
    now_ms = int(time.time() * 1000)
    code = auth.generate_6digit_code()
    expires_at = now_ms + config.CODE_TTL_SECONDS * 1000

    with db.get_conn() as conn:
        db.check_rate_limit(conn, f"resend:email:{email}", config.RATE_LIMIT_CODE, config.RATE_LIMIT_WINDOW_SECONDS)
        user = db.get_user_by_email(conn, email)
        if not user or user["email_verified"]:
            return {"status": "sent", "email": email}
        last_row = conn.execute(
            """
            SELECT created_at FROM login_codes
            WHERE email = %s AND purpose = 'verify_email'
            ORDER BY created_at DESC LIMIT 1
            """,
            (email,),
        ).fetchone()
        if last_row and now_ms - int(last_row["created_at"]) < config.CODE_RESEND_COOLDOWN_SECONDS * 1000:
            raise HTTPException(
                status_code=status.HTTP_429_TOO_MANY_REQUESTS,
                detail={"code": "code_cooldown", "message": "Please wait before requesting another code"},
            )
        conn.execute(
            """
            INSERT INTO login_codes (email, purpose, code_hash, created_at, expires_at)
            VALUES (%s, 'verify_email', %s, %s, %s)
            """,
            (email, auth.hash_token(code), now_ms, expires_at),
        )
        email_service.send_code_email(email, code, "verify_email")

    return {"status": "sent", "email": email}


@router.post("/auth/login")
def login(payload: LoginRequest, request: Request):
    email = auth.normalize_email(payload.email)
    ip = _client_ip(request)
    now_ms = int(time.time() * 1000)

    with db.get_conn() as conn:
        db.check_rate_limit(conn, f"login:email:{email}", config.RATE_LIMIT_LOGIN, config.RATE_LIMIT_WINDOW_SECONDS)
        db.check_rate_limit(conn, f"login:ip:{ip}", config.RATE_LIMIT_LOGIN * 2, config.RATE_LIMIT_WINDOW_SECONDS)

        user = db.get_user_by_email(conn, email)
        if not user or not auth.verify_password(user["password_hash"], payload.password):
            raise HTTPException(
                status_code=status.HTTP_401_UNAUTHORIZED,
                detail={"code": "invalid_credentials", "message": "Invalid email or password"},
            )
        if user["blocked"]:
            raise HTTPException(
                status_code=status.HTTP_403_FORBIDDEN,
                detail={"code": "account_blocked", "message": "Account is blocked"},
            )
        if not user["email_verified"]:
            raise HTTPException(
                status_code=status.HTTP_403_FORBIDDEN,
                detail={"code": "email_not_verified", "message": "Email is not verified"},
            )

        raw_token = auth.generate_device_token()
        token_hash = auth.hash_token(raw_token)
        device_id = str(uuid.uuid4())
        device_name = (payload.device_name or "Kapsula Device").strip()[:120]

        conn.execute(
            """
            INSERT INTO devices (id, user_id, name, token_hash, created_at, last_seen_at)
            VALUES (%s, %s, %s, %s, %s, %s)
            """,
            (device_id, user["id"], device_name, token_hash, now_ms, now_ms),
        )

    return {
        "token": raw_token,
        "device_id": device_id,
        "user_id": user["id"],
        "email": user["email"],
        "plan": user["plan"],
        "subscription_expires_at": user["subscription_expires_at"],
        "storage_limit_bytes": user["storage_limit_bytes"],
    }


@router.post("/auth/logout")
def logout(auth_ctx: auth.AuthContext = Depends(auth.get_current_auth)):
    now_ms = int(time.time() * 1000)
    with db.get_conn() as conn:
        conn.execute(
            "UPDATE devices SET revoked_at = %s WHERE id = %s",
            (now_ms, auth_ctx.device["id"]),
        )
    return {"status": "logged_out"}


@router.post("/auth/password-reset/request")
def password_reset_request(payload: PasswordResetRequest):
    email = auth.normalize_email(payload.email)
    now_ms = int(time.time() * 1000)
    code = auth.generate_6digit_code()
    expires_at = now_ms + config.CODE_TTL_SECONDS * 1000

    with db.get_conn() as conn:
        db.check_rate_limit(conn, f"pwreset_req:email:{email}", config.RATE_LIMIT_CODE, config.RATE_LIMIT_WINDOW_SECONDS)
        user = db.get_user_by_email(conn, email)
        if user and not user["blocked"]:
            last_row = conn.execute(
                """
                SELECT created_at FROM login_codes
                WHERE email = %s AND purpose = 'reset_password'
                ORDER BY created_at DESC LIMIT 1
                """,
                (email,),
            ).fetchone()
            if last_row and now_ms - int(last_row["created_at"]) < config.CODE_RESEND_COOLDOWN_SECONDS * 1000:
                raise HTTPException(
                    status_code=status.HTTP_429_TOO_MANY_REQUESTS,
                    detail={"code": "code_cooldown", "message": "Please wait before requesting another code"},
                )
            conn.execute(
                """
                INSERT INTO login_codes (email, purpose, code_hash, created_at, expires_at)
                VALUES (%s, 'reset_password', %s, %s, %s)
                """,
                (email, auth.hash_token(code), now_ms, expires_at),
            )
            email_service.send_code_email(email, code, "reset_password")

    return {"status": "ok"}


@router.post("/auth/password-reset/confirm")
def password_reset_confirm(payload: PasswordResetConfirmRequest):
    email = auth.normalize_email(payload.email)
    if len(payload.new_password) < 8:
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail={"code": "weak_password", "message": "Password must be at least 8 characters"},
        )
    now_ms = int(time.time() * 1000)
    code_hash = auth.hash_token(payload.code.strip())

    with db.get_conn() as conn:
        db.check_rate_limit(conn, f"pwreset_conf:email:{email}", config.RATE_LIMIT_CODE, config.RATE_LIMIT_WINDOW_SECONDS)
        row = conn.execute(
            """
            SELECT id, code_hash, expires_at, used_at
            FROM login_codes
            WHERE email = %s AND purpose = 'reset_password'
            ORDER BY created_at DESC
            LIMIT 1
            """,
            (email,),
        ).fetchone()
        if (
            not row
            or row["used_at"] is not None
            or int(row["expires_at"]) < now_ms
            or not hmac.compare_digest(str(row["code_hash"]), code_hash)
        ):
            raise HTTPException(
                status_code=status.HTTP_400_BAD_REQUEST,
                detail={"code": "invalid_or_expired_code", "message": "Invalid or expired reset code"},
            )
        user = db.get_user_by_email(conn, email)
        if not user:
            raise HTTPException(
                status_code=status.HTTP_400_BAD_REQUEST,
                detail={"code": "invalid_or_expired_code", "message": "Invalid or expired reset code"},
            )

        conn.execute("UPDATE login_codes SET used_at = %s WHERE id = %s", (now_ms, row["id"]))
        conn.execute(
            "UPDATE users SET password_hash = %s WHERE id = %s",
            (auth.hash_password(payload.new_password), user["id"]),
        )
        conn.execute(
            "UPDATE devices SET revoked_at = %s WHERE user_id = %s AND revoked_at IS NULL",
            (now_ms, user["id"]),
        )

    return {"status": "password_updated"}


@router.get("/account")
def get_account(auth_ctx: auth.AuthContext = Depends(auth.get_current_auth)):
    user = auth_ctx.user
    with db.get_conn() as conn:
        used_bytes = db.compute_storage_used_bytes(conn, user["id"])
        device_rows = conn.execute(
            """
            SELECT id, name, created_at, last_seen_at
            FROM devices
            WHERE user_id = %s AND revoked_at IS NULL
            ORDER BY created_at ASC
            """,
            (user["id"],),
        ).fetchall()

    devices = [
        {
            "id": d["id"],
            "name": d["name"],
            "created_at": d["created_at"],
            "last_seen_at": d["last_seen_at"],
            "current": d["id"] == auth_ctx.device["id"],
        }
        for d in device_rows
    ]
    return {
        "email": user["email"],
        "plan": user["plan"],
        "subscription_expires_at": user["subscription_expires_at"],
        "storage_used_bytes": used_bytes,
        "storage_limit_bytes": user["storage_limit_bytes"],
        "devices": devices,
    }


@router.post("/devices/{device_id}/revoke")
def revoke_device(device_id: str, auth_ctx: auth.AuthContext = Depends(auth.get_current_auth)):
    if device_id == auth_ctx.device["id"]:
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail={"code": "cannot_revoke_current_device", "message": "Cannot revoke the current device"},
        )
    now_ms = int(time.time() * 1000)
    with db.get_conn() as conn:
        cur = conn.execute(
            """
            UPDATE devices
            SET revoked_at = %s
            WHERE id = %s AND user_id = %s AND revoked_at IS NULL
            """,
            (now_ms, device_id, auth_ctx.user["id"]),
        )
        if cur.rowcount == 0:
            raise HTTPException(
                status_code=status.HTTP_404_NOT_FOUND,
                detail={"code": "device_not_found", "message": "Device not found"},
            )
    return {"status": "revoked", "device_id": device_id}


# --- v2 Sync ---


@router.get("/sync", response_model=SyncV2PullResponse)
def sync_v2_pull(
    since: int = Query(default=0, ge=0),
    limit: int = Query(default=500, ge=1, le=2000),
    x_vault_id: Optional[str] = Header(default=None),
    auth_ctx: auth.AuthContext = Depends(auth.get_current_auth),
):
    now_ms = int(time.time() * 1000)
    owner_id = auth_ctx.user["id"]
    fetch_limit = limit + 1

    with db.get_conn() as conn:
        vault_id = auth.resolve_v2_vault_id(conn, auth_ctx.user, x_vault_id)

        f_rows = conn.execute(
            """
            SELECT id, parent_id, encrypted_name, depth, created_at, updated_at, deleted, version, seq
            FROM folders
            WHERE owner_id = %s AND vault_id = %s AND seq > %s
            ORDER BY seq ASC
            LIMIT %s
            """,
            (owner_id, vault_id, since, fetch_limit),
        ).fetchall()

        n_rows = conn.execute(
            """
            SELECT id, folder_id, encrypted_title, encrypted_content, created_at, updated_at, deleted, version, seq
            FROM notes
            WHERE owner_id = %s AND vault_id = %s AND seq > %s
            ORDER BY seq ASC
            LIMIT %s
            """,
            (owner_id, vault_id, since, fetch_limit),
        ).fetchall()

        b_rows = conn.execute(
            """
            SELECT id, note_id, encrypted_title, encrypted_content, created_at, deleted, seq
            FROM note_backups
            WHERE owner_id = %s AND vault_id = %s AND seq > %s
            ORDER BY seq ASC
            LIMIT %s
            """,
            (owner_id, vault_id, since, fetch_limit),
        ).fetchall()

        a_rows = conn.execute(
            """
            SELECT id, note_id, mime_type, encrypted_file_name, size_bytes, created_at, deleted, seq
            FROM attachments
            WHERE owner_id = %s AND vault_id = %s AND seq > %s
            ORDER BY seq ASC
            LIMIT %s
            """,
            (owner_id, vault_id, since, fetch_limit),
        ).fetchall()

    tagged: List[Tuple[int, str, Dict[str, Any]]] = []
    for r in f_rows:
        tagged.append((int(r["seq"]), "folder", dict(r)))
    for r in n_rows:
        tagged.append((int(r["seq"]), "note", dict(r)))
    for r in b_rows:
        tagged.append((int(r["seq"]), "backup", dict(r)))
    for r in a_rows:
        tagged.append((int(r["seq"]), "attachment", dict(r)))

    tagged.sort(key=lambda item: item[0])
    has_more = len(tagged) > limit
    page = tagged[:limit]
    next_cursor = page[-1][0] if page else since

    folders: List[FolderItem] = []
    notes: List[NoteItem] = []
    backups: List[BackupItem] = []
    attachments: List[AttachmentMetaItem] = []

    for _, kind, r in page:
        if kind == "folder":
            folders.append(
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
            )
        elif kind == "note":
            notes.append(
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
            )
        elif kind == "backup":
            backups.append(
                BackupItem(
                    id=r["id"],
                    note_id=r["note_id"],
                    encrypted_title=r["encrypted_title"],
                    encrypted_content=r["encrypted_content"],
                    created_at=r["created_at"],
                    deleted=bool(r["deleted"]),
                )
            )
        else:
            attachments.append(
                AttachmentMetaItem(
                    id=r["id"],
                    note_id=r["note_id"],
                    mime_type=r["mime_type"],
                    encrypted_file_name=r["encrypted_file_name"],
                    size_bytes=int(r["size_bytes"]),
                    created_at=r["created_at"],
                    deleted=bool(r["deleted"]),
                )
            )

    return SyncV2PullResponse(
        folders=folders,
        notes=notes,
        backups=backups,
        attachments=attachments,
        next_cursor=next_cursor,
        has_more=has_more,
        server_time=now_ms,
    )


@router.post("/sync/push", response_model=SyncPushResponse)
def sync_v2_push(
    payload: SyncV2PushRequest,
    request: Request,
    x_vault_id: Optional[str] = Header(default=None),
    auth_ctx: auth.AuthContext = Depends(auth.get_current_auth),
):
    auth.check_subscription_active(auth_ctx.user)

    content_length = auth.parse_content_length(request.headers.get("content-length"))
    if content_length is not None and content_length > config.MAX_PUSH_BODY_BYTES:
        raise HTTPException(
            status_code=status.HTTP_413_REQUEST_ENTITY_TOO_LARGE,
            detail=f"Push payload exceeds the {config.MAX_PUSH_BODY_BYTES}-byte limit",
        )

    owner_id = auth_ctx.user["id"]
    now_ms = int(time.time() * 1000)
    applied_folders = []
    applied_notes = []
    applied_backups = []
    applied_attachments = []
    conflicts = []
    folder_conflicts = []

    with db.get_conn() as conn:
        db.acquire_owner_lock(conn, owner_id)
        vault_id = auth.resolve_v2_vault_id(conn, auth_ctx.user, x_vault_id)

        for f in payload.folders:
            existing = conn.execute(
                """
                SELECT id, parent_id, encrypted_name, depth, created_at, updated_at, deleted, version
                FROM folders WHERE owner_id = %s AND vault_id = %s AND id = %s
                """,
                (owner_id, vault_id, f.id),
            ).fetchone()
            if existing is None:
                new_ver = 1
                seq = db.next_sync_seq(conn)
                conn.execute(
                    """
                    INSERT INTO folders (owner_id, vault_id, id, parent_id, encrypted_name, depth, created_at, updated_at, server_updated_at, seq, deleted, version)
                    VALUES (%s, %s, %s, %s, %s, %s, %s, %s, %s, %s, %s, %s)
                    """,
                    (
                        owner_id,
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
                    WHERE owner_id = %s AND vault_id = %s AND id = %s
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
                        owner_id,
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
                FROM notes WHERE owner_id = %s AND vault_id = %s AND id = %s
                """,
                (owner_id, vault_id, n.id),
            ).fetchone()
            if existing is None:
                new_ver = 1
                seq = db.next_sync_seq(conn)
                conn.execute(
                    """
                    INSERT INTO notes (owner_id, vault_id, id, folder_id, encrypted_title, encrypted_content, created_at, updated_at, server_updated_at, seq, deleted, version)
                    VALUES (%s, %s, %s, %s, %s, %s, %s, %s, %s, %s, %s, %s)
                    """,
                    (
                        owner_id,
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
                    WHERE owner_id = %s AND vault_id = %s AND id = %s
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
                        owner_id,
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
                VALUES (%s, %s, %s, %s, %s, %s, %s, %s, %s, %s)
                ON CONFLICT (owner_id, vault_id, id) DO UPDATE SET
                    deleted = EXCLUDED.deleted,
                    server_updated_at = EXCLUDED.server_updated_at,
                    seq = EXCLUDED.seq
                """,
                (
                    owner_id,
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
            seq = db.next_sync_seq(conn)
            conn.execute(
                """
                INSERT INTO attachments (owner_id, vault_id, id, note_id, mime_type, encrypted_file_name, encrypted_data_b64, size_bytes, created_at, server_updated_at, seq, deleted)
                VALUES (%s, %s, %s, %s, %s, %s, '', %s, %s, %s, %s, %s)
                ON CONFLICT (owner_id, vault_id, id) DO UPDATE SET
                    deleted = EXCLUDED.deleted,
                    size_bytes = CASE WHEN EXCLUDED.deleted THEN 0 ELSE GREATEST(attachments.size_bytes, EXCLUDED.size_bytes) END,
                    server_updated_at = EXCLUDED.server_updated_at,
                    seq = EXCLUDED.seq
                """,
                (
                    owner_id,
                    vault_id,
                    a.id,
                    a.note_id,
                    a.mime_type,
                    a.encrypted_file_name,
                    0 if a.deleted else max(0, a.size_bytes),
                    a.created_at,
                    now_ms,
                    seq,
                    bool(a.deleted),
                ),
            )
            if a.deleted:
                conn.execute(
                    "DELETE FROM attachment_bodies WHERE owner_id = %s AND vault_id = %s AND id = %s",
                    (owner_id, vault_id, a.id),
                )
            applied_attachments.append(a.id)

        used_bytes = db.compute_storage_used_bytes(conn, owner_id)
        limit_bytes = int(auth_ctx.user["storage_limit_bytes"])
        if used_bytes > limit_bytes:
            raise HTTPException(
                status_code=status.HTTP_413_REQUEST_ENTITY_TOO_LARGE,
                detail={
                    "code": "storage_limit_exceeded",
                    "used_bytes": used_bytes,
                    "limit_bytes": limit_bytes,
                },
            )

    if applied_folders or applied_notes or applied_backups or applied_attachments:
        try:
            push_service.notify_vault_changed(vault_id, owner_id=owner_id)
        except Exception:
            logger.exception(
                "Failed to send push notification for owner_id=%s vault_id=%s",
                owner_id,
                vault_id,
            )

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


@router.post("/push/register")
def push_v2_register(
    payload: PushTokenRequest,
    x_vault_id: Optional[str] = Header(default=None),
    auth_ctx: auth.AuthContext = Depends(auth.get_current_auth),
):
    auth.check_subscription_active(auth_ctx.user)
    token = _validate_push_token(payload.token)
    owner_id = auth_ctx.user["id"]
    with db.get_conn() as conn:
        vault_id = auth.resolve_v2_vault_id(conn, auth_ctx.user, x_vault_id)
        db.upsert_push_token(conn, owner_id, vault_id, token)
    return {"status": "ok"}


@router.post("/push/unregister")
def push_v2_unregister(
    payload: PushTokenRequest,
    x_vault_id: Optional[str] = Header(default=None),
    auth_ctx: auth.AuthContext = Depends(auth.get_current_auth),
):
    auth.check_subscription_active(auth_ctx.user)
    token = _validate_push_token(payload.token)
    owner_id = auth_ctx.user["id"]
    with db.get_conn() as conn:
        vault_id = auth.resolve_v2_vault_id(conn, auth_ctx.user, x_vault_id)
        db.delete_push_token(conn, owner_id, vault_id, token)
    return {"status": "ok"}


# --- v2 Binary Attachments ---


@router.put("/attachments/{attachment_id}")
async def upload_v2_attachment(
    attachment_id: str,
    request: Request,
    x_vault_id: Optional[str] = Header(default=None),
    auth_ctx: auth.AuthContext = Depends(auth.get_current_auth),
):
    auth.check_subscription_active(auth_ctx.user)

    content_length = auth.parse_content_length(request.headers.get("content-length"))
    if content_length is not None and content_length > config.MAX_V2_ATTACHMENT_BYTES:
        raise HTTPException(
            status_code=status.HTTP_413_REQUEST_ENTITY_TOO_LARGE,
            detail=f"Attachment exceeds the {config.MAX_V2_ATTACHMENT_BYTES}-byte limit",
        )
    body = await request.body()
    if len(body) > config.MAX_V2_ATTACHMENT_BYTES:
        raise HTTPException(
            status_code=status.HTTP_413_REQUEST_ENTITY_TOO_LARGE,
            detail=f"Attachment exceeds the {config.MAX_V2_ATTACHMENT_BYTES}-byte limit",
        )

    owner_id = auth_ctx.user["id"]
    now_ms = int(time.time() * 1000)

    with db.get_conn() as conn:
        db.acquire_owner_lock(conn, owner_id)
        vault_id = auth.resolve_v2_vault_id(conn, auth_ctx.user, x_vault_id)

        meta = conn.execute(
            """
            SELECT id, deleted FROM attachments
            WHERE owner_id = %s AND vault_id = %s AND id = %s
            """,
            (owner_id, vault_id, attachment_id),
        ).fetchone()
        if not meta or meta["deleted"]:
            raise HTTPException(
                status_code=status.HTTP_404_NOT_FOUND,
                detail={"code": "attachment_not_found", "message": "Attachment metadata not found or deleted"},
            )

        conn.execute(
            """
            INSERT INTO attachment_bodies (owner_id, vault_id, id, body)
            VALUES (%s, %s, %s, %s)
            ON CONFLICT (owner_id, vault_id, id) DO UPDATE SET body = EXCLUDED.body
            """,
            (owner_id, vault_id, attachment_id, body),
        )
        seq = db.next_sync_seq(conn)
        conn.execute(
            """
            UPDATE attachments
            SET size_bytes = %s, seq = %s, server_updated_at = %s
            WHERE owner_id = %s AND vault_id = %s AND id = %s
            """,
            (len(body), seq, now_ms, owner_id, vault_id, attachment_id),
        )

        used_bytes = db.compute_storage_used_bytes(conn, owner_id)
        limit_bytes = int(auth_ctx.user["storage_limit_bytes"])
        if used_bytes > limit_bytes:
            raise HTTPException(
                status_code=status.HTTP_413_REQUEST_ENTITY_TOO_LARGE,
                detail={
                    "code": "storage_limit_exceeded",
                    "used_bytes": used_bytes,
                    "limit_bytes": limit_bytes,
                },
            )

    return {"status": "ok", "id": attachment_id, "size_bytes": len(body)}


@router.get("/attachments/{attachment_id}")
def download_v2_attachment(
    attachment_id: str,
    x_vault_id: Optional[str] = Header(default=None),
    auth_ctx: auth.AuthContext = Depends(auth.get_current_auth),
):
    owner_id = auth_ctx.user["id"]
    with db.get_conn() as conn:
        if x_vault_id is not None:
            vault_id = auth.resolve_v2_vault_id(conn, auth_ctx.user, x_vault_id)
        else:
            vault_id = auth_ctx.user.get("vault_id")

        if vault_id:
            row = conn.execute(
                """
                SELECT ab.body
                FROM attachments a
                JOIN attachment_bodies ab
                  ON ab.owner_id = a.owner_id AND ab.vault_id = a.vault_id AND ab.id = a.id
                WHERE a.owner_id = %s AND a.vault_id = %s AND a.id = %s AND NOT a.deleted
                """,
                (owner_id, vault_id, attachment_id),
            ).fetchone()
        else:
            row = conn.execute(
                """
                SELECT ab.body
                FROM attachments a
                JOIN attachment_bodies ab
                  ON ab.owner_id = a.owner_id AND ab.vault_id = a.vault_id AND ab.id = a.id
                WHERE a.owner_id = %s AND a.id = %s AND NOT a.deleted
                """,
                (owner_id, attachment_id),
            ).fetchone()

    if not row:
        raise HTTPException(
            status_code=status.HTTP_404_NOT_FOUND,
            detail={"code": "attachment_not_found", "message": "Attachment not found"},
        )
    return Response(content=bytes(row["body"]), media_type="application/octet-stream")
