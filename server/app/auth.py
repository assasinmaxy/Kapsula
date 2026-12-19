import hashlib
import os
import secrets
import time
from dataclasses import dataclass
from typing import Any, Dict, Optional

from argon2 import PasswordHasher
from argon2.exceptions import InvalidHashError, VerifyMismatchError
from fastapi import Header, HTTPException, status

from . import config, db

_ph = PasswordHasher()


def hash_password(password: str) -> str:
    return _ph.hash(password)


def verify_password(password_hash: str, password: str) -> bool:
    try:
        return _ph.verify(password_hash, password)
    except (VerifyMismatchError, InvalidHashError):
        return False


def generate_device_token() -> str:
    # 32 bytes = 256 bits
    return secrets.token_hex(32)


def hash_token(token: str) -> str:
    return hashlib.sha256(token.encode("utf-8")).hexdigest()


def generate_6digit_code() -> str:
    return f"{secrets.randbelow(1_000_000):06d}"


def normalize_email(email: str) -> str:
    cleaned = email.strip().lower()
    if not cleaned or "@" not in cleaned or "." not in cleaned.split("@", 1)[1]:
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail={"code": "invalid_email", "message": "Invalid email address"},
        )
    return cleaned


def sanitize_vault_id(raw_vault_id: Optional[str]) -> str:
    if not raw_vault_id:
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail="Missing or invalid X-Vault-Id header",
        )
    cleaned = raw_vault_id.strip()
    if not config.VAULT_ID_RE.match(cleaned):
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail="Missing or invalid X-Vault-Id header",
        )
    return cleaned


def _get_server_token() -> str:
    return os.environ.get("KAPSULA_SERVER_TOKEN", config.SERVER_TOKEN).strip()


def verify_auth(
    authorization: Optional[str] = Header(default=None),
    x_vault_id: Optional[str] = Header(default=None),
) -> str:
    server_token = _get_server_token()
    if server_token:
        if not authorization or not authorization.startswith("Bearer "):
            raise HTTPException(
                status_code=status.HTTP_401_UNAUTHORIZED,
                detail="Missing Bearer token",
            )
        token = authorization.removeprefix("Bearer ").strip()
        if token != server_token:
            raise HTTPException(
                status_code=status.HTTP_403_FORBIDDEN,
                detail="Invalid server token",
            )
    return sanitize_vault_id(x_vault_id)


def verify_auth_optional(
    authorization: Optional[str] = Header(default=None),
) -> None:
    server_token = _get_server_token()
    if not server_token:
        return
    if not authorization or not authorization.startswith("Bearer "):
        raise HTTPException(
            status_code=status.HTTP_401_UNAUTHORIZED,
            detail="Missing Bearer token",
        )
    token = authorization.removeprefix("Bearer ").strip()
    if token != server_token:
        raise HTTPException(
            status_code=status.HTTP_403_FORBIDDEN,
            detail="Invalid server token",
        )


@dataclass
class AuthContext:
    user: Dict[str, Any]
    device: Dict[str, Any]


def get_current_auth(
    authorization: Optional[str] = Header(default=None),
) -> AuthContext:
    if not authorization or not authorization.startswith("Bearer "):
        raise HTTPException(
            status_code=status.HTTP_401_UNAUTHORIZED,
            detail={"code": "missing_token", "message": "Missing Bearer token"},
        )
    raw_token = authorization.removeprefix("Bearer ").strip()
    if not raw_token:
        raise HTTPException(
            status_code=status.HTTP_401_UNAUTHORIZED,
            detail={"code": "missing_token", "message": "Missing Bearer token"},
        )
    token_hash = hash_token(raw_token)
    now_ms = int(time.time() * 1000)

    with db.get_conn() as conn:
        row = conn.execute(
            """
            SELECT
                d.id AS d_id, d.user_id AS d_user_id, d.name AS d_name,
                d.created_at AS d_created_at, d.last_seen_at AS d_last_seen_at,
                d.revoked_at AS d_revoked_at,
                u.id AS u_id, u.email AS u_email, u.email_verified AS u_email_verified,
                u.plan AS u_plan, u.subscription_expires_at AS u_subscription_expires_at,
                u.storage_limit_bytes AS u_storage_limit_bytes, u.blocked AS u_blocked,
                u.vault_id AS u_vault_id, u.created_at AS u_created_at
            FROM devices d
            JOIN users u ON u.id = d.user_id
            WHERE d.token_hash = %s
            """,
            (token_hash,),
        ).fetchone()
        if not row or row["d_revoked_at"] is not None:
            raise HTTPException(
                status_code=status.HTTP_401_UNAUTHORIZED,
                detail={"code": "invalid_token", "message": "Invalid or revoked token"},
            )
        if row["u_blocked"]:
            raise HTTPException(
                status_code=status.HTTP_403_FORBIDDEN,
                detail={"code": "account_blocked", "message": "Account is blocked"},
            )
        if not row["u_email_verified"]:
            raise HTTPException(
                status_code=status.HTTP_403_FORBIDDEN,
                detail={"code": "email_not_verified", "message": "Email is not verified"},
            )
        if now_ms - int(row["d_last_seen_at"]) > 5000:
            conn.execute(
                "UPDATE devices SET last_seen_at = %s WHERE id = %s",
                (now_ms, row["d_id"]),
            )

    user = {
        "id": row["u_id"],
        "email": row["u_email"],
        "email_verified": row["u_email_verified"],
        "plan": row["u_plan"],
        "subscription_expires_at": row["u_subscription_expires_at"],
        "storage_limit_bytes": row["u_storage_limit_bytes"],
        "blocked": row["u_blocked"],
        "vault_id": row["u_vault_id"],
        "created_at": row["u_created_at"],
    }
    device = {
        "id": row["d_id"],
        "user_id": row["d_user_id"],
        "name": row["d_name"],
        "created_at": row["d_created_at"],
        "last_seen_at": row["d_last_seen_at"],
    }
    return AuthContext(user=user, device=device)


def resolve_v2_vault_id(conn, user: Dict[str, Any], raw_vault_id: Optional[str]) -> str:
    vault_id = sanitize_vault_id(raw_vault_id)
    existing = user.get("vault_id")
    if existing is None:
        conn.execute(
            "UPDATE users SET vault_id = %s WHERE id = %s AND vault_id IS NULL",
            (vault_id, user["id"]),
        )
        row = conn.execute("SELECT vault_id FROM users WHERE id = %s", (user["id"],)).fetchone()
        existing = row["vault_id"] if row else vault_id
    if existing != vault_id:
        raise HTTPException(
            status_code=status.HTTP_409_CONFLICT,
            detail={"code": "vault_id_mismatch", "message": "X-Vault-Id does not match this account's vault"},
        )
    return vault_id


def check_subscription_active(user: Dict[str, Any]) -> None:
    expires_at = user.get("subscription_expires_at")
    if expires_at is not None and int(expires_at) < int(time.time() * 1000):
        raise HTTPException(
            status_code=status.HTTP_402_PAYMENT_REQUIRED,
            detail={"code": "subscription_expired"},
        )
