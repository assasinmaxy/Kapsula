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

if [ -f .env ] && grep -q "^KAPSULA_SERVER_TOKEN=" .env; then
  TOKEN=$(grep "^KAPSULA_SERVER_TOKEN=" .env | cut -d= -f2-)
  echo "Using existing KAPSULA_SERVER_TOKEN from .env"
else
  TOKEN=$(openssl rand -hex 24 2>/dev/null || python3 -c "import secrets; print(secrets.token_hex(24))")
fi

cat > .env <<EOF
KAPSULA_PORT=${PORT}
KAPSULA_SERVER_TOKEN=${TOKEN}
EOF

docker compose up -d --build

IP_ADDR=$(hostname -I 2>/dev/null | awk '{print $1}' || echo "<SERVER_IP>")

echo ""
echo "=== Kapsula Server is running ==="
echo "URL for Android app : http://${IP_ADDR}:${PORT}"
echo "Server Token        : ${TOKEN}"
echo ""
echo "Save this token! Enter it in Kapsula app -> Settings -> Sync Server."
