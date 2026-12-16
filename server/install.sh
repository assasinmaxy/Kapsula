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

mkdir -p ./data/snapshots

cat > .env <<EOF
KAPSULA_PORT=${PORT}
KAPSULA_SERVER_TOKEN=
EOF

docker compose up -d --build

IP_ADDR=$(hostname -I 2>/dev/null | awk '{print $1}' || echo "<SERVER_IP>")

echo ""
echo "=== Kapsula Server is running ==="
echo "URL for Android app          : http://${IP_ADDR}:${PORT}"
echo "Download encrypted DB (web)  : http://${IP_ADDR}:${PORT}/"
echo "Encrypted files on server    : $(pwd)/data/snapshots/ and $(pwd)/data/kapsula.db"
echo ""
echo "Zero-knowledge mode: the server only stores encrypted data and never receives your encryption key."
