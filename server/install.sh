#!/usr/bin/env bash
set -euo pipefail

echo "=== Kapsula Server Installer ==="

if ! command -v docker >/dev/null 2>&1; then
  echo "Error: Docker is not installed. Install Docker first: https://docs.docker.com/engine/install/"
  exit 1
fi

if ! docker compose version >/dev/null 2>&1; then
  echo "Error: Docker Compose plugin is not installed."
  exit 1
fi

read -r -p "Port to expose Kapsula server [8080]: " INPUT_PORT
PORT="${INPUT_PORT:-8080}"

gen_secret() {
  if command -v openssl >/dev/null 2>&1; then
    openssl rand -hex 24
  else
    python3 -c 'import secrets; print(secrets.token_hex(24))'
  fi
}

PG_PASS="$(gen_secret)"
SERVER_TOKEN="$(gen_secret)"

mkdir -p ./data/snapshots

cat > .env <<EOF
KAPSULA_PORT=${PORT}
KAPSULA_WORKERS=2
KAPSULA_CLOUD_MODE=0
KAPSULA_DEV_MODE=0
KAPSULA_SERVER_TOKEN=${SERVER_TOKEN}
POSTGRES_USER=kapsula
POSTGRES_PASSWORD=${PG_PASS}
POSTGRES_DB=kapsula
KAPSULA_DATABASE_URL=postgresql://kapsula:${PG_PASS}@postgres:5432/kapsula
KAPSULA_SMTP_HOST=
KAPSULA_SMTP_PORT=587
KAPSULA_SMTP_USER=
KAPSULA_SMTP_PASSWORD=
KAPSULA_SMTP_FROM=
KAPSULA_SMTP_TLS=1
KAPSULA_FCM_SERVICE_ACCOUNT_FILE=
KAPSULA_FCM_ENABLED=0
EOF

docker compose up -d --build

IP_ADDR=$(hostname -I 2>/dev/null | awk '{print $1}' || echo "<SERVER_IP>")

echo ""
echo "=== Kapsula Server is running ==="
echo "URL for Android app          : http://${IP_ADDR}:${PORT}"
echo "Server token (v1 self-host)  : ${SERVER_TOKEN}"
echo "Snapshots directory          : $(pwd)/data/snapshots/"
echo ""
echo "Zero-knowledge mode: the server only stores encrypted data and never receives your encryption key."
