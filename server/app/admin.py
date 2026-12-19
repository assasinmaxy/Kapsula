import argparse
import sys
import time
from typing import Optional

from . import auth, config, db


def _parse_limit(limit_mb: Optional[int], limit_bytes: Optional[int]) -> Optional[int]:
    if limit_bytes is not None:
        return limit_bytes
    if limit_mb is not None:
        return limit_mb * 1024 * 1024
    return None


def _parse_expires(days: Optional[int], expires_at: Optional[int], forever: bool = False):
    if forever:
        return True, None
    if expires_at is not None:
        return True, expires_at
    if days is not None:
        return True, int(time.time() * 1000) + days * 86400 * 1000
    return False, None


def main(argv=None) -> int:
    parser = argparse.ArgumentParser(prog="python -m app.admin", description="Kapsula admin CLI")
    sub = parser.add_subparsers(dest="command", required=True)

    p_create = sub.add_parser("create-user", help="Create a new user")
    p_create.add_argument("email")
    p_create.add_argument("password")
    p_create.add_argument("--plan", default="free")
    p_create.add_argument("--limit-mb", type=int, default=None)
    p_create.add_argument("--limit-bytes", type=int, default=None)
    p_create.add_argument("--days", type=int, default=None)
    p_create.add_argument("--expires-at", type=int, default=None)
    p_create.add_argument("--unverified", action="store_true")

    p_pw = sub.add_parser("set-password", help="Update user password")
    p_pw.add_argument("email")
    p_pw.add_argument("password")

    p_blk = sub.add_parser("block", help="Block user")
    p_blk.add_argument("email")

    p_unblk = sub.add_parser("unblock", help="Unblock user")
    p_unblk.add_argument("email")

    p_plan = sub.add_parser("set-plan", help="Update user plan, expiry, or storage limit")
    p_plan.add_argument("email")
    p_plan.add_argument("--plan", default=None)
    p_plan.add_argument("--days", type=int, default=None)
    p_plan.add_argument("--expires-at", type=int, default=None)
    p_plan.add_argument("--forever", action="store_true")
    p_plan.add_argument("--limit-mb", type=int, default=None)
    p_plan.add_argument("--limit-bytes", type=int, default=None)

    sub.add_parser("list", help="List all users")

    args = parser.parse_args(argv)
    db.init_db()

    if args.command == "create-user":
        email = args.email.strip().lower()
        if len(args.password) < 8:
            print("Error: password must be at least 8 characters", file=sys.stderr)
            return 1
        limit_bytes = _parse_limit(args.limit_mb, args.limit_bytes)
        _, exp_ms = _parse_expires(args.days, args.expires_at, forever=False)
        with db.get_conn() as conn:
            if db.get_user_by_email(conn, email):
                print(f"Error: user {email} already exists", file=sys.stderr)
                return 1
            user = db.create_user(
                conn,
                email=email,
                password_hash=auth.hash_password(args.password),
                email_verified=not args.unverified,
                plan=args.plan,
                storage_limit_bytes=limit_bytes if limit_bytes is not None else config.DEFAULT_STORAGE_LIMIT_BYTES,
                subscription_expires_at=exp_ms,
            )
            print(f"Created user {user['email']} (id={user['id']}, plan={user['plan']}, verified={user['email_verified']})")
        return 0

    if args.command == "set-password":
        email = args.email.strip().lower()
        if len(args.password) < 8:
            print("Error: password must be at least 8 characters", file=sys.stderr)
            return 1
        with db.get_conn() as conn:
            ok = db.set_user_password(conn, email, auth.hash_password(args.password))
        if not ok:
            print(f"Error: user {email} not found", file=sys.stderr)
            return 1
        print(f"Password updated for {email}")
        return 0

    if args.command == "block":
        email = args.email.strip().lower()
        with db.get_conn() as conn:
            ok = db.set_user_blocked(conn, email, True)
        if not ok:
            print(f"Error: user {email} not found", file=sys.stderr)
            return 1
        print(f"Blocked {email}")
        return 0

    if args.command == "unblock":
        email = args.email.strip().lower()
        with db.get_conn() as conn:
            ok = db.set_user_blocked(conn, email, False)
        if not ok:
            print(f"Error: user {email} not found", file=sys.stderr)
            return 1
        print(f"Unblocked {email}")
        return 0

    if args.command == "set-plan":
        email = args.email.strip().lower()
        limit_bytes = _parse_limit(args.limit_mb, args.limit_bytes)
        upd_exp, exp_ms = _parse_expires(args.days, args.expires_at, forever=args.forever)
        with db.get_conn() as conn:
            ok = db.set_user_plan(
                conn,
                email=email,
                plan=args.plan,
                subscription_expires_at=exp_ms,
                update_expires=upd_exp,
                storage_limit_bytes=limit_bytes,
            )
        if not ok:
            print(f"Error: user {email} not found or nothing to update", file=sys.stderr)
            return 1
        print(f"Updated plan for {email}")
        return 0

    if args.command == "list":
        with db.get_conn() as conn:
            users = db.list_users(conn)
        if not users:
            print("No users.")
            return 0
        for u in users:
            used_mb = u["storage_used_bytes"] / (1024 * 1024)
            limit_mb = u["storage_limit_bytes"] / (1024 * 1024)
            exp = u["subscription_expires_at"] if u["subscription_expires_at"] is not None else "forever"
            print(
                f"{u['id']} | {u['email']} | plan={u['plan']} | verified={u['email_verified']} | "
                f"blocked={u['blocked']} | used={used_mb:.2f}/{limit_mb:.0f} MB | expires={exp}"
            )
        return 0

    return 1


if __name__ == "__main__":
    raise SystemExit(main())
