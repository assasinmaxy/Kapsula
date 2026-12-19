import logging
import os
import smtplib
from email.message import EmailMessage

from fastapi import HTTPException, status

logger = logging.getLogger("kapsula.email")


def _is_dev_mode() -> bool:
    return os.environ.get("KAPSULA_DEV_MODE", "0").strip() in ("1", "true", "TRUE", "yes")


def send_code_email(to_email: str, code: str, purpose: str) -> None:
    smtp_host = os.environ.get("KAPSULA_SMTP_HOST", "").strip()
    if not smtp_host:
        if _is_dev_mode():
            logger.warning("[DEV MODE] Email code for %s (%s): %s", to_email, purpose, code)
            print(f"[DEV MODE] Email code for {to_email} ({purpose}): {code}", flush=True)
            return
        raise HTTPException(
            status_code=status.HTTP_503_SERVICE_UNAVAILABLE,
            detail={"code": "smtp_not_configured", "message": "Email delivery is not configured"},
        )

    smtp_port = int(os.environ.get("KAPSULA_SMTP_PORT", "587"))
    smtp_user = os.environ.get("KAPSULA_SMTP_USER", "").strip()
    smtp_password = os.environ.get("KAPSULA_SMTP_PASSWORD", "").strip()
    smtp_from = os.environ.get("KAPSULA_SMTP_FROM", "").strip() or smtp_user or "noreply@kapsula.app"
    smtp_tls = os.environ.get("KAPSULA_SMTP_TLS", "1").strip().lower()

    if purpose == "verify_email":
        subject = "Kapsula: Email Verification Code"
        body = (
            f"Your Kapsula email verification code is: {code}\n\n"
            "This code expires in 15 minutes."
        )
    else:
        subject = "Kapsula: Password Reset Code"
        body = (
            f"Your Kapsula password reset code is: {code}\n\n"
            "This code expires in 15 minutes. If you did not request this, ignore this email."
        )

    msg = EmailMessage()
    msg["Subject"] = subject
    msg["From"] = smtp_from
    msg["To"] = to_email
    msg.set_content(body)

    try:
        if smtp_tls in ("ssl", "465"):
            with smtplib.SMTP_SSL(smtp_host, smtp_port, timeout=15) as server:
                if smtp_user and smtp_password:
                    server.login(smtp_user, smtp_password)
                server.send_message(msg)
        else:
            with smtplib.SMTP(smtp_host, smtp_port, timeout=15) as server:
                if smtp_tls in ("1", "true", "yes", "starttls"):
                    server.starttls()
                if smtp_user and smtp_password:
                    server.login(smtp_user, smtp_password)
                server.send_message(msg)
    except Exception as exc:
        logger.error("Failed to send email to %s: %s", to_email, exc)
        raise HTTPException(
            status_code=status.HTTP_503_SERVICE_UNAVAILABLE,
            detail={"code": "smtp_delivery_failed", "message": "Failed to send email"},
        ) from exc
