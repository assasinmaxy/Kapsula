import os
import sys
import time
import uuid
from types import SimpleNamespace
from unittest.mock import MagicMock, patch

import pytest
from fastapi import HTTPException

SERVER_DIR = os.path.abspath(os.path.join(os.path.dirname(__file__), ".."))
if SERVER_DIR not in sys.path:
    sys.path.insert(0, SERVER_DIR)

from app import auth, db, main, v2_routes  # noqa: E402
from app.models import PasswordResetConfirmRequest, ResendCodeRequest  # noqa: E402


def _make_request(peer_host: str, x_forwarded_for: str | None = None):
    headers = {}
    if x_forwarded_for is not None:
        headers["x-forwarded-for"] = x_forwarded_for
    return SimpleNamespace(
        client=SimpleNamespace(host=peer_host),
        headers=headers,
    )


# --- H-3: fail-closed when KAPSULA_SERVER_TOKEN is unset in non-dev mode ---


def test_verify_auth_fails_closed_without_server_token_in_non_dev(monkeypatch):
    monkeypatch.setenv("KAPSULA_SERVER_TOKEN", "")
    monkeypatch.setenv("KAPSULA_DEV_MODE", "0")
    vault_id = f"vault-{uuid.uuid4().hex}"

    with pytest.raises(HTTPException) as exc:
        auth.verify_auth(authorization=None, x_vault_id=vault_id)
    assert exc.value.status_code == 503
    assert exc.value.detail["code"] == "server_token_not_configured"

    with pytest.raises(HTTPException) as exc_opt:
        auth.verify_auth_optional(authorization=None)
    assert exc_opt.value.status_code == 503
    assert exc_opt.value.detail["code"] == "server_token_not_configured"


def test_verify_auth_allows_missing_token_in_dev_mode(monkeypatch, tmp_path):
    monkeypatch.setenv("KAPSULA_SERVER_TOKEN", "")
    monkeypatch.setenv("KAPSULA_DEV_MODE", "1")
    monkeypatch.setenv("KAPSULA_ALLOWED_VAULTS", "")
    monkeypatch.setenv("KAPSULA_ALLOWED_VAULTS_FILE", str(tmp_path / "allowed.txt"))
    monkeypatch.setenv("KAPSULA_AUTO_CAPTURE", "1")
    auth.reset_allowlist_cache()
    try:
        vault_id = f"vault-{uuid.uuid4().hex}"
        assert auth.verify_auth(authorization=None, x_vault_id=vault_id) == vault_id
        assert auth.verify_auth_optional(authorization=None) is None
    finally:
        auth.reset_allowlist_cache()


def test_verify_auth_uses_compare_digest_for_token(monkeypatch, tmp_path):
    secret = "super-secret-token-123"
    monkeypatch.setenv("KAPSULA_SERVER_TOKEN", secret)
    monkeypatch.setenv("KAPSULA_DEV_MODE", "0")
    monkeypatch.setenv("KAPSULA_ALLOWED_VAULTS", "")
    monkeypatch.setenv("KAPSULA_ALLOWED_VAULTS_FILE", str(tmp_path / "allowed.txt"))
    monkeypatch.setenv("KAPSULA_AUTO_CAPTURE", "1")
    auth.reset_allowlist_cache()
    try:
        vault_id = f"vault-{uuid.uuid4().hex}"
        with patch("app.auth.hmac.compare_digest", wraps=auth.hmac.compare_digest) as spy:
            assert auth.verify_auth(authorization=f"Bearer {secret}", x_vault_id=vault_id) == vault_id
            spy.assert_called_once_with(secret, secret)

        with pytest.raises(HTTPException) as exc:
            auth.verify_auth(authorization="Bearer wrong-token", x_vault_id=vault_id)
        assert exc.value.status_code == 403
    finally:
        auth.reset_allowlist_cache()


# --- H-5: _client_ip X-Forwarded-For spoofing hardening ---


def test_client_ip_ignores_xff_from_untrusted_peer(monkeypatch):
    monkeypatch.setenv("KAPSULA_TRUSTED_PROXIES", "127.0.0.1,::1,10.0.0.0/8")
    req = _make_request("203.0.113.50", x_forwarded_for="1.2.3.4, 5.6.7.8")
    assert v2_routes._client_ip(req) == "203.0.113.50"


def test_client_ip_picks_rightmost_untrusted_hop_from_trusted_proxy(monkeypatch):
    monkeypatch.setenv("KAPSULA_TRUSTED_PROXIES", "127.0.0.1,::1,10.0.0.0/8,172.16.0.0/12")
    req = _make_request("172.18.0.5", x_forwarded_for="1.1.1.1, 198.51.100.42, 10.0.0.2")
    assert v2_routes._client_ip(req) == "198.51.100.42"


# --- M-4: Safe Content-Length parsing ---


@pytest.mark.parametrize("bad_value", ["abc", "-1", "-100", "12.5"])
def test_parse_content_length_rejects_invalid_and_negative(bad_value):
    with pytest.raises(HTTPException) as exc:
        auth.parse_content_length(bad_value)
    assert exc.value.status_code == 400
    assert exc.value.detail["code"] == "invalid_content_length"


def test_parse_content_length_valid_and_empty():
    assert auth.parse_content_length(None) is None
    assert auth.parse_content_length("") is None
    assert auth.parse_content_length("0") == 0
    assert auth.parse_content_length("4096") == 4096


# --- M-5: password-reset/confirm uniform 400 error ---


def test_password_reset_confirm_returns_uniform_400_when_user_missing():
    fake_conn = MagicMock()
    now_ms = int(time.time() * 1000)
    code = "123456"
    fake_conn.execute.return_value.fetchone.return_value = {
        "id": 1,
        "code_hash": auth.hash_token(code),
        "expires_at": now_ms + 60_000,
        "used_at": None,
    }
    fake_cm = MagicMock()
    fake_cm.__enter__.return_value = fake_conn
    fake_cm.__exit__.return_value = False

    req = PasswordResetConfirmRequest(
        email="missing@example.com",
        code=code,
        new_password="newstrongpassword",
    )
    with patch("app.v2_routes.db.get_conn", return_value=fake_cm), \
         patch("app.v2_routes.db.check_rate_limit"), \
         patch("app.v2_routes.db.get_user_by_email", return_value=None):
        with pytest.raises(HTTPException) as exc:
            v2_routes.password_reset_confirm(req)
    assert exc.value.status_code == 400
    assert exc.value.detail["code"] == "invalid_or_expired_code"


# --- M-11: resend-code uniform response ---


@pytest.mark.parametrize("user_obj", [None, {"email": "u@example.com", "email_verified": True}])
def test_resend_code_uniform_response_for_missing_or_verified_user(user_obj):
    fake_conn = MagicMock()
    fake_cm = MagicMock()
    fake_cm.__enter__.return_value = fake_conn
    fake_cm.__exit__.return_value = False

    req = ResendCodeRequest(email="u@example.com")
    with patch("app.v2_routes.db.get_conn", return_value=fake_cm), \
         patch("app.v2_routes.db.check_rate_limit"), \
         patch("app.v2_routes.db.get_user_by_email", return_value=user_obj), \
         patch("app.v2_routes.email_service.send_code_email") as send_mock:
        resp = v2_routes.resend_code(req)
    assert resp == {"status": "sent", "email": "u@example.com"}
    send_mock.assert_not_called()


# --- L-1: download_snapshot_by_name rejects mismatched X-Vault-Id ---


def test_download_snapshot_by_name_rejects_mismatched_vault_id():
    vault_a = f"vaultA-{uuid.uuid4().hex}"
    vault_b = f"vaultB-{uuid.uuid4().hex}"

    with pytest.raises(HTTPException) as exc:
        main.download_snapshot_by_name(f"{vault_a}.enc", x_vault_id=vault_b, _=None)
    assert exc.value.status_code == 403


# --- L-5: prune_expired_auth_tables ---


def test_prune_expired_auth_tables_executes_expected_deletes():
    fake_conn = MagicMock()
    now_ms = 1_700_000_000_000
    expected_cutoff_ms = now_ms - 24 * 60 * 60 * 1000
    expected_cutoff_s = (now_ms // 1000) - 24 * 60 * 60

    db.prune_expired_auth_tables(fake_conn, now_ms=now_ms)

    assert fake_conn.execute.call_count == 2
    sql1, params1 = fake_conn.execute.call_args_list[0].args
    assert "DELETE FROM login_codes" in sql1
    assert params1 == (expected_cutoff_ms, expected_cutoff_ms)

    sql2, params2 = fake_conn.execute.call_args_list[1].args
    assert "DELETE FROM rate_limits" in sql2
    assert params2 == (expected_cutoff_s,)
