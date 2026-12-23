import hashlib
import logging
import os
import threading
from typing import Optional, Protocol

from . import config, db

logger = logging.getLogger("kapsula.push")

MAX_PUSH_TOKEN_LENGTH = 4096

_sender_lock = threading.Lock()
_test_sender: Optional["PushSender"] = None
_cached_firebase_sender: Optional["FirebasePushSender"] = None
_cached_service_account_file: Optional[str] = None


class PushSender(Protocol):
    def send_vault_changed(self, vault_id: str, owner_id: str = "") -> int:
        """Send a silent sync-changed push to all devices registered for the vault.

        Returns the number of messages successfully sent.
        """
        ...


class NoopPushSender:
    """Fallback sender used when FCM is disabled, unconfigured, or unavailable."""

    def send_vault_changed(self, vault_id: str, owner_id: str = "") -> int:
        logger.debug(
            "FCM push disabled/unconfigured; skipping notification for owner_id=%s vault_id=%s",
            owner_id,
            vault_id,
        )
        return 0


class FirebasePushSender:
    """Firebase Cloud Messaging sender for silent data-only sync notifications."""

    def __init__(self, service_account_file: str) -> None:
        self.service_account_file = service_account_file
        self._init_lock = threading.Lock()
        self._app = None
        self._messaging = None
        self._unavailable = False

    def _ensure_initialized(self) -> bool:
        if self._unavailable:
            return False
        if self._app is not None and self._messaging is not None:
            return True

        with self._init_lock:
            if self._unavailable:
                return False
            if self._app is not None and self._messaging is not None:
                return True
            try:
                import firebase_admin
                from firebase_admin import credentials, messaging
            except ImportError:
                logger.warning(
                    "firebase-admin package is not installed; disabling FCM push notifications"
                )
                self._unavailable = True
                return False

            if not os.path.isfile(self.service_account_file):
                logger.warning(
                    "FCM service account file not found: %s; disabling push notifications",
                    self.service_account_file,
                )
                self._unavailable = True
                return False

            digest = hashlib.sha256(self.service_account_file.encode("utf-8")).hexdigest()[:12]
            app_name = f"kapsula_fcm_{digest}"
            try:
                if app_name in firebase_admin._apps:
                    self._app = firebase_admin.get_app(app_name)
                else:
                    cred = credentials.Certificate(self.service_account_file)
                    self._app = firebase_admin.initialize_app(cred, name=app_name)
                self._messaging = messaging
                return True
            except Exception:
                logger.exception(
                    "Failed to initialize Firebase Admin SDK from %s",
                    self.service_account_file,
                )
                self._unavailable = True
                return False

    def send_vault_changed(self, vault_id: str, owner_id: str = "") -> int:
        if not self._ensure_initialized():
            return 0

        try:
            with db.get_conn() as conn:
                tokens = db.list_push_tokens(conn, owner_id, vault_id)
        except Exception:
            logger.exception(
                "Failed to load push tokens for owner_id=%s vault_id=%s",
                owner_id,
                vault_id,
            )
            return 0

        if not tokens:
            return 0

        messaging = self._messaging
        sent = 0
        unregistered_tokens = []
        for token in tokens:
            message = messaging.Message(
                data={"type": "sync_changed", "vault_id": vault_id},
                token=token,
                android=messaging.AndroidConfig(priority="high"),
            )
            try:
                messaging.send(message, app=self._app)
                sent += 1
            except messaging.UnregisteredError:
                logger.info(
                    "Removing unregistered FCM token for owner_id=%s vault_id=%s",
                    owner_id,
                    vault_id,
                )
                unregistered_tokens.append(token)
            except Exception:
                logger.warning(
                    "Failed to send FCM push for owner_id=%s vault_id=%s",
                    owner_id,
                    vault_id,
                    exc_info=True,
                )

        if unregistered_tokens:
            try:
                with db.get_conn() as conn:
                    for bad_token in unregistered_tokens:
                        db.delete_push_token(conn, owner_id, vault_id, bad_token)
            except Exception:
                logger.exception(
                    "Failed to remove unregistered FCM tokens for owner_id=%s vault_id=%s",
                    owner_id,
                    vault_id,
                )

        return sent


def _resolve_fcm_config() -> tuple[bool, str]:
    sa_file = os.environ.get("KAPSULA_FCM_SERVICE_ACCOUNT_FILE", config.FCM_SERVICE_ACCOUNT_FILE).strip()
    raw_enabled = os.environ.get("KAPSULA_FCM_ENABLED")
    if raw_enabled is None or not raw_enabled.strip():
        enabled = bool(sa_file and os.path.isfile(sa_file))
    else:
        enabled = raw_enabled.strip().lower() in ("1", "true", "yes", "on")
    return enabled, sa_file


def get_push_sender() -> PushSender:
    global _cached_firebase_sender, _cached_service_account_file

    with _sender_lock:
        if _test_sender is not None:
            return _test_sender

        enabled, sa_file = _resolve_fcm_config()
        if not enabled or not sa_file:
            return NoopPushSender()

        if _cached_firebase_sender is None or _cached_service_account_file != sa_file:
            _cached_firebase_sender = FirebasePushSender(sa_file)
            _cached_service_account_file = sa_file
        return _cached_firebase_sender


def set_push_sender_for_tests(sender: Optional[PushSender]) -> None:
    """Override the push sender for tests; pass None to reset."""
    global _test_sender
    with _sender_lock:
        _test_sender = sender


def notify_vault_changed(vault_id: str, owner_id: str = "") -> int:
    """Notify registered devices for a vault when push tokens exist."""
    try:
        with db.get_conn() as conn:
            tokens = db.list_push_tokens(conn, owner_id, vault_id)
        if not tokens:
            return 0
        return get_push_sender().send_vault_changed(vault_id=vault_id, owner_id=owner_id)
    except Exception:
        logger.exception(
            "Failed to notify vault changed for owner_id=%s vault_id=%s",
            owner_id,
            vault_id,
        )
        return 0
