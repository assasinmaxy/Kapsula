import hashlib
import hmac
import logging
import os
import secrets
import threading
import time
from collections import deque
from dataclasses import dataclass
from typing import Any, Deque, Dict, Optional, Set, Tuple

from argon2 import PasswordHasher
from argon2.exceptions import InvalidHashError, VerifyMismatchError
from fastapi import Header, HTTPException, Request, status

from . import config, db

logger = logging.getLogger("kapsula.auth")

_ph = PasswordHasher()

# Allowlist cache & synchronization
_allowlist_lock = threading.Lock()
_allowlist_cache_file: Optional[str] = None
_allowlist_cache_mtime_ns: Optional[int] = None
_allowlist_cache_size: Optional[int] = None
_allowlist_cache_expires_at: float = 0.0
_allowlist_cache_values: Set[str] = set()

# In-memory sliding window rate limiter for v1 sync endpoints
_rate_limit_lock = threading.Lock()
_vault_hits: Dict[str, Deque[float]] = {}
_ip_hits: Dict[str, Deque[float]] = {}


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


def _is_dev_mode() -> bool:
    return _parse_bool_env("KAPSULA_DEV_MODE", config.DEV_MODE)


def parse_content_length(header_value: Optional[str]) -> Optional[int]:
    if header_value is None or not header_value.strip():
        return None
    try:
        value = int(header_value.strip())
    except ValueError:
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail={"code": "invalid_content_length", "message": "Invalid Content-Length header"},
        )
    if value < 0:
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail={"code": "invalid_content_length", "message": "Invalid Content-Length header"},
        )
    return value


def _get_server_token() -> str:
    return os.environ.get("KAPSULA_SERVER_TOKEN", config.SERVER_TOKEN).strip()


def _parse_bool_env(name: str, default: bool) -> bool:
    raw = os.environ.get(name)
    if raw is None:
        return default
    return raw.strip().lower() in ("1", "true", "yes", "on")


def _get_allowed_vaults_env() -> Set[str]:
    raw = os.environ.get("KAPSULA_ALLOWED_VAULTS", config.ALLOWED_VAULTS)
    result: Set[str] = set()
    for part in raw.split(","):
        vid = part.strip()
        if vid:
            result.add(vid)
    return result


def _get_allowed_vaults_file() -> str:
    return os.environ.get("KAPSULA_ALLOWED_VAULTS_FILE", config.ALLOWED_VAULTS_FILE).strip()


def _get_auto_capture() -> bool:
    return _parse_bool_env("KAPSULA_AUTO_CAPTURE", config.AUTO_CAPTURE)


def _get_max_vaults() -> int:
    raw = os.environ.get("KAPSULA_MAX_VAULTS")
    if raw is None or not raw.strip():
        return config.MAX_VAULTS
    try:
        return int(raw.strip())
    except ValueError:
        return config.MAX_VAULTS


def _get_allowlist_cache_ttl() -> float:
    raw = os.environ.get("KAPSULA_ALLOWED_VAULTS_CACHE_TTL_SECONDS")
    if raw is None or not raw.strip():
        return config.ALLOWED_VAULTS_CACHE_TTL_SECONDS
    try:
        return max(0.0, float(raw.strip()))
    except ValueError:
        return config.ALLOWED_VAULTS_CACHE_TTL_SECONDS


def _parse_allowlist_file(path: str) -> Set[str]:
    result: Set[str] = set()
    try:
        with open(path, "r", encoding="utf-8") as f:
            for line in f:
                # Strip inline comments starting with '#'
                cleaned = line.split("#", 1)[0].strip()
                if cleaned:
                    result.add(cleaned)
    except FileNotFoundError:
        return set()
    return result


def reset_allowlist_cache() -> None:
    """Clear the cached allowlist (useful in tests)."""
    global _allowlist_cache_file, _allowlist_cache_mtime_ns, _allowlist_cache_size
    global _allowlist_cache_expires_at, _allowlist_cache_values
    with _allowlist_lock:
        _allowlist_cache_file = None
        _allowlist_cache_mtime_ns = None
        _allowlist_cache_size = None
        _allowlist_cache_expires_at = 0.0
        _allowlist_cache_values = set()


def _load_file_allowlist_locked(path: str, now: float) -> Set[str]:
    """Load allowed vault IDs from file using mtime/size + short TTL cache.

    Caller must hold _allowlist_lock.
    """
    global _allowlist_cache_file, _allowlist_cache_mtime_ns, _allowlist_cache_size
    global _allowlist_cache_expires_at, _allowlist_cache_values

    if not path:
        return set()

    try:
        st = os.stat(path)
        mtime_ns = st.st_mtime_ns
        size = st.st_size
    except FileNotFoundError:
        mtime_ns = None
        size = None

    ttl = _get_allowlist_cache_ttl()
    same_file = (
        _allowlist_cache_file == path
        and _allowlist_cache_mtime_ns == mtime_ns
        and _allowlist_cache_size == size
    )
    if same_file and now < _allowlist_cache_expires_at:
        return set(_allowlist_cache_values)

    values = _parse_allowlist_file(path) if mtime_ns is not None else set()
    _allowlist_cache_file = path
    _allowlist_cache_mtime_ns = mtime_ns
    _allowlist_cache_size = size
    _allowlist_cache_expires_at = now + ttl
    _allowlist_cache_values = set(values)
    return values


def _append_auto_captured_vault_locked(path: str, vault_id: str) -> None:
    """Append the first auto-captured vault_id to allowed_vaults.txt.

    Caller must hold _allowlist_lock.
    """
    global _allowlist_cache_file, _allowlist_cache_mtime_ns, _allowlist_cache_size
    global _allowlist_cache_expires_at, _allowlist_cache_values

    parent = os.path.dirname(path)
    if parent:
        os.makedirs(parent, exist_ok=True)
    ts = time.strftime("%Y-%m-%d %H:%M:%S UTC", time.gmtime())
    line = f"{vault_id} # auto-captured on {ts}\n"
    needs_leading_newline = False
    if os.path.isfile(path) and os.path.getsize(path) > 0:
        with open(path, "rb") as rf:
            rf.seek(-1, os.SEEK_END)
            if rf.read(1) != b"\n":
                needs_leading_newline = True
    with open(path, "a", encoding="utf-8") as wf:
        if needs_leading_newline:
            wf.write("\n")
        wf.write(line)

    # Immediately refresh cache so the next request sees the captured vault.
    try:
        st = os.stat(path)
        _allowlist_cache_mtime_ns = st.st_mtime_ns
        _allowlist_cache_size = st.st_size
    except OSError:
        _allowlist_cache_mtime_ns = None
        _allowlist_cache_size = None
    _allowlist_cache_file = path
    _allowlist_cache_values = _parse_allowlist_file(path)
    _allowlist_cache_expires_at = time.monotonic() + _get_allowlist_cache_ttl()


def enforce_vault_allowlist(vault_id: str) -> str:
    """Check vault_id against env + file allowlist with optional first-vault auto-capture."""
    env_allowed = _get_allowed_vaults_env()
    allowlist_file = _get_allowed_vaults_file()
    auto_capture = _get_auto_capture()
    max_vaults = _get_max_vaults()

    with _allowlist_lock:
        file_allowed = _load_file_allowlist_locked(allowlist_file, time.monotonic())
        combined = env_allowed | file_allowed

        if vault_id in combined:
            return vault_id

        if not combined and auto_capture and allowlist_file:
            if max_vaults <= 0:
                logger.warning(
                    "Rejected vault_id=%s: KAPSULA_MAX_VAULTS=%s prevents auto-capture",
                    vault_id,
                    max_vaults,
                )
                raise HTTPException(
                    status_code=status.HTTP_403_FORBIDDEN,
                    detail={
                        "code": "vault_not_allowed",
                        "message": "This device is not allowed because the server vault limit has been reached.",
                        "vault_id": vault_id,
                    },
                )
            _append_auto_captured_vault_locked(allowlist_file, vault_id)
            logger.info(
                "Auto-captured first vault_id=%s into %s",
                vault_id,
                allowlist_file,
            )
            return vault_id

        if len(combined) >= max_vaults:
            logger.warning(
                "Rejected vault_id=%s: not in allowlist and server max vaults reached (%d/%d). "
                "Add it to %s to allow this device.",
                vault_id,
                len(combined),
                max_vaults,
                allowlist_file or "KAPSULA_ALLOWED_VAULTS",
            )
        else:
            logger.warning(
                "Rejected vault_id=%s: not in server allowlist. "
                "Add this vault ID to %s (or KAPSULA_ALLOWED_VAULTS) to allow this device.",
                vault_id,
                allowlist_file or "KAPSULA_ALLOWED_VAULTS",
            )
        raise HTTPException(
            status_code=status.HTTP_403_FORBIDDEN,
            detail={
                "code": "vault_not_allowed",
                "message": (
                    "This device is not in the server's allowlist. "
                    "Ask the server admin to add this vault ID to allowed_vaults.txt "
                    "or KAPSULA_ALLOWED_VAULTS."
                ),
                "vault_id": vault_id,
            },
        )


def reset_rate_limits() -> None:
    """Clear in-memory and DB-backed v1 sync rate-limit state (useful in tests)."""
    with _rate_limit_lock:
        _vault_hits.clear()
        _ip_hits.clear()
    try:
        with db.get_conn() as conn:
            conn.execute("DELETE FROM rate_limits WHERE key LIKE 'v1sync:%'")
    except Exception:
        pass


def _get_sync_rate_limit_config() -> Tuple[int, int, int]:
    def _read_int(name: str, default: int) -> int:
        raw = os.environ.get(name)
        if raw is None or not raw.strip():
            return default
        try:
            return int(raw.strip())
        except ValueError:
            return default

    window = _read_int("KAPSULA_SYNC_RATE_LIMIT_WINDOW_SECONDS", config.SYNC_RATE_LIMIT_WINDOW_SECONDS)
    per_vault = _read_int("KAPSULA_SYNC_RATE_LIMIT_PER_VAULT", config.SYNC_RATE_LIMIT_PER_VAULT)
    per_ip = _read_int("KAPSULA_SYNC_RATE_LIMIT_PER_IP", config.SYNC_RATE_LIMIT_PER_IP)
    return max(1, window), per_vault, per_ip


def _check_sliding_window(buckets: Dict[str, Deque[float]], key: str, now: float, window: int, limit: int) -> bool:
    if limit <= 0:
        return True
    cutoff = now - window
    dq = buckets.get(key)
    if dq is None:
        dq = deque()
        buckets[key] = dq
    while dq and dq[0] <= cutoff:
        dq.popleft()
    if len(dq) >= limit:
        return False
    dq.append(now)
    return True


def check_sync_rate_limit(vault_id: str, request: Optional[Request]) -> None:
    """Enforce per-vault and per-IP rate limits for v1 sync (DB-backed when available)."""
    window, per_vault, per_ip = _get_sync_rate_limit_config()
    client_ip = request.client.host if (request is not None and request.client is not None) else ""

    try:
        with db.get_conn() as conn:
            if per_vault > 0:
                db.check_rate_limit(conn, f"v1sync:vault:{vault_id}", per_vault, window)
            if client_ip and per_ip > 0:
                db.check_rate_limit(conn, f"v1sync:ip:{client_ip}", per_ip, window)
        return
    except HTTPException:
        raise
    except Exception:
        logger.warning("Falling back to in-memory v1 sync rate limiter (DB unavailable)")

    now = time.monotonic()
    with _rate_limit_lock:
        if not _check_sliding_window(_vault_hits, vault_id, now, window, per_vault):
            logger.warning("Rate limit exceeded for vault_id=%s (%d/%ds)", vault_id, per_vault, window)
            raise HTTPException(
                status_code=status.HTTP_429_TOO_MANY_REQUESTS,
                detail={
                    "code": "rate_limit_exceeded",
                    "message": "Too many sync requests for this vault. Please retry shortly.",
                },
            )
        if client_ip and not _check_sliding_window(_ip_hits, client_ip, now, window, per_ip):
            logger.warning("Rate limit exceeded for ip=%s (%d/%ds)", client_ip, per_ip, window)
            raise HTTPException(
                status_code=status.HTTP_429_TOO_MANY_REQUESTS,
                detail={
                    "code": "rate_limit_exceeded",
                    "message": "Too many sync requests from this IP address. Please retry shortly.",
                },
            )


def verify_auth(
    authorization: Optional[str] = Header(default=None),
    x_vault_id: Optional[str] = Header(default=None),
) -> str:
    server_token = _get_server_token()
    if not server_token:
        if not _is_dev_mode():
            raise HTTPException(
                status_code=status.HTTP_503_SERVICE_UNAVAILABLE,
                detail={
                    "code": "server_token_not_configured",
                    "message": "KAPSULA_SERVER_TOKEN must be configured in non-dev mode",
                },
            )
    else:
        if not authorization or not authorization.startswith("Bearer "):
            raise HTTPException(
                status_code=status.HTTP_401_UNAUTHORIZED,
                detail="Missing Bearer token",
            )
        token = authorization.removeprefix("Bearer ").strip()
        if not hmac.compare_digest(token, server_token):
            raise HTTPException(
                status_code=status.HTTP_403_FORBIDDEN,
                detail="Invalid server token",
            )
    vault_id = sanitize_vault_id(x_vault_id)
    return enforce_vault_allowlist(vault_id)


def verify_auth_optional(
    authorization: Optional[str] = Header(default=None),
) -> None:
    server_token = _get_server_token()
    if not server_token:
        if not _is_dev_mode():
            raise HTTPException(
                status_code=status.HTTP_503_SERVICE_UNAVAILABLE,
                detail={
                    "code": "server_token_not_configured",
                    "message": "KAPSULA_SERVER_TOKEN must be configured in non-dev mode",
                },
            )
        return
    if not authorization or not authorization.startswith("Bearer "):
        raise HTTPException(
            status_code=status.HTTP_401_UNAUTHORIZED,
            detail="Missing Bearer token",
        )
    token = authorization.removeprefix("Bearer ").strip()
    if not hmac.compare_digest(token, server_token):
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
