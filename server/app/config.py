import os
import re

DATABASE_URL = os.environ.get(
    "KAPSULA_DATABASE_URL",
    "postgresql://kapsula:kapsula@localhost:5432/kapsula",
).strip()

SNAPSHOTS_DIR = os.environ.get("KAPSULA_SNAPSHOTS_DIR", "/data/snapshots")
DB_PATH = os.environ.get("KAPSULA_DB_PATH", "/data/kapsula.db")

# Self-hosted v1 vault-id allowlist & auto-capture
ALLOWED_VAULTS = os.environ.get("KAPSULA_ALLOWED_VAULTS", "").strip()
ALLOWED_VAULTS_FILE = os.environ.get(
    "KAPSULA_ALLOWED_VAULTS_FILE",
    os.path.join(os.path.dirname(DB_PATH) or "/data", "allowed_vaults.txt"),
).strip()
AUTO_CAPTURE = os.environ.get("KAPSULA_AUTO_CAPTURE", "1").strip() in ("1", "true", "TRUE", "yes")
MAX_VAULTS = int(os.environ.get("KAPSULA_MAX_VAULTS", "3"))
ALLOWED_VAULTS_CACHE_TTL_SECONDS = float(os.environ.get("KAPSULA_ALLOWED_VAULTS_CACHE_TTL_SECONDS", "5"))

# Rate limits for self-hosted v1 sync endpoints (in-memory sliding window)
SYNC_RATE_LIMIT_WINDOW_SECONDS = int(os.environ.get("KAPSULA_SYNC_RATE_LIMIT_WINDOW_SECONDS", "60"))
SYNC_RATE_LIMIT_PER_VAULT = int(os.environ.get("KAPSULA_SYNC_RATE_LIMIT_PER_VAULT", "120"))
SYNC_RATE_LIMIT_PER_IP = int(os.environ.get("KAPSULA_SYNC_RATE_LIMIT_PER_IP", "300"))

SERVER_TOKEN = os.environ.get("KAPSULA_SERVER_TOKEN", "").strip()
CLOUD_MODE = os.environ.get("KAPSULA_CLOUD_MODE", "0").strip() in ("1", "true", "TRUE", "yes")
DEV_MODE = os.environ.get("KAPSULA_DEV_MODE", "0").strip() in ("1", "true", "TRUE", "yes")
TRUSTED_PROXIES = os.environ.get(
    "KAPSULA_TRUSTED_PROXIES",
    "127.0.0.1,::1,172.16.0.0/12,10.0.0.0/8,192.168.0.0/16",
).strip()

VAULT_ID_RE = re.compile(r"^[A-Za-z0-9_-]{16,128}$")

# Payload limits (bytes)
MAX_SNAPSHOT_BYTES = int(os.environ.get("KAPSULA_MAX_SNAPSHOT_BYTES", str(64 * 1024 * 1024)))
MAX_PUSH_BODY_BYTES = int(os.environ.get("KAPSULA_MAX_PUSH_BODY_BYTES", str(96 * 1024 * 1024)))
MAX_ATTACHMENT_B64_LEN = int(os.environ.get("KAPSULA_MAX_ATTACHMENT_B64_LEN", str(32 * 1024 * 1024)))
MAX_V2_ATTACHMENT_BYTES = int(os.environ.get("KAPSULA_MAX_V2_ATTACHMENT_BYTES", str(24 * 1024 * 1024)))

DEFAULT_STORAGE_LIMIT_BYTES = int(
    os.environ.get("KAPSULA_DEFAULT_STORAGE_LIMIT_BYTES", str(250 * 1024 * 1024))
)

# Verification / reset code settings
CODE_TTL_SECONDS = int(os.environ.get("KAPSULA_CODE_TTL_SECONDS", str(15 * 60)))
CODE_RESEND_COOLDOWN_SECONDS = int(os.environ.get("KAPSULA_CODE_RESEND_COOLDOWN_SECONDS", "60"))

# Rate limits (in-DB)
RATE_LIMIT_WINDOW_SECONDS = int(os.environ.get("KAPSULA_RATE_LIMIT_WINDOW_SECONDS", "3600"))
RATE_LIMIT_REGISTER = int(os.environ.get("KAPSULA_RATE_LIMIT_REGISTER", "20"))
RATE_LIMIT_LOGIN = int(os.environ.get("KAPSULA_RATE_LIMIT_LOGIN", "30"))
RATE_LIMIT_CODE = int(os.environ.get("KAPSULA_RATE_LIMIT_CODE", "15"))

# SMTP settings
SMTP_HOST = os.environ.get("KAPSULA_SMTP_HOST", "").strip()
SMTP_PORT = int(os.environ.get("KAPSULA_SMTP_PORT", "587"))
SMTP_USER = os.environ.get("KAPSULA_SMTP_USER", "").strip()
SMTP_PASSWORD = os.environ.get("KAPSULA_SMTP_PASSWORD", "").strip()
SMTP_FROM = os.environ.get("KAPSULA_SMTP_FROM", "").strip() or SMTP_USER or "noreply@kapsula.app"
SMTP_TLS = os.environ.get("KAPSULA_SMTP_TLS", "1").strip()

# FCM push notifications (optional; auto-enabled when service account file exists)
FCM_SERVICE_ACCOUNT_FILE = os.environ.get("KAPSULA_FCM_SERVICE_ACCOUNT_FILE", "").strip()
_fcm_enabled_raw = os.environ.get("KAPSULA_FCM_ENABLED")
if _fcm_enabled_raw is None or not _fcm_enabled_raw.strip():
    FCM_ENABLED = bool(FCM_SERVICE_ACCOUNT_FILE and os.path.isfile(FCM_SERVICE_ACCOUNT_FILE))
else:
    FCM_ENABLED = _fcm_enabled_raw.strip().lower() in ("1", "true", "yes", "on")
