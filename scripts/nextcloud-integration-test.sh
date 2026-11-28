#!/usr/bin/env bash
# Runs the sync integration test against a throwaway Nextcloud in Docker.
# The container, its data and its random password are removed at the end.
set -euo pipefail

IMAGE="nextcloud:35.0.3-apache"
NAME="tohoop-it-nextcloud"
PORT="${TOHOOP_IT_PORT:-8089}"
USER_NAME="tohoop-it"
PASSWORD="$(openssl rand -hex 16)"

cleanup() { docker rm -f "$NAME" >/dev/null 2>&1 || true; }
trap cleanup EXIT
cleanup

echo "Starting $IMAGE on http://localhost:$PORT ..."
docker run -d --name "$NAME" -p "127.0.0.1:$PORT:80" \
  -e SQLITE_DATABASE=nextcloud \
  -e NEXTCLOUD_ADMIN_USER="$USER_NAME" \
  -e NEXTCLOUD_ADMIN_PASSWORD="$PASSWORD" \
  -e NEXTCLOUD_TRUSTED_DOMAINS="localhost" \
  "$IMAGE" >/dev/null

echo "Waiting for the installation to finish ..."
for _ in $(seq 1 120); do
  if curl -fs "http://localhost:$PORT/status.php" | grep -q '"installed":true'; then
    break
  fi
  sleep 2
done
curl -fs "http://localhost:$PORT/status.php" | grep -q '"installed":true' || { echo "Nextcloud did not start" >&2; exit 1; }

TOHOOP_IT_URL="http://localhost:$PORT" TOHOOP_IT_USER="$USER_NAME" TOHOOP_IT_PASSWORD="$PASSWORD" \
  ./gradlew :core:data:desktopIntegrationTest --console=plain
