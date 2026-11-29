#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
# An isolated, disposable test database; never targets a developer/AWS database.
container="salah-guestbook-test-$$"
cleanup() { docker rm -f "$container" >/dev/null 2>&1 || true; }
trap cleanup EXIT
export DB_PASSWORD="$(python3 -c 'import secrets; print(secrets.token_hex(24))')"
docker run -d --name "$container" -p 127.0.0.1::3306 \
  -e MARIADB_RANDOM_ROOT_PASSWORD=yes -e MARIADB_DATABASE=guestbook \
  -e MARIADB_USER=guestbook -e MARIADB_PASSWORD="$DB_PASSWORD" mariadb:11.4 >/dev/null
ready=false
for attempt in {1..60}; do
  if docker exec "$container" healthcheck.sh --connect --innodb_initialized >/dev/null 2>&1; then
    ready=true; break
  fi
  sleep 2
done
if [[ "$ready" != true ]]; then
  echo 'Test database did not become ready.' >&2
  exit 1
fi
export APP_ENV=local RUN_DB_TESTS=true DB_HOST=127.0.0.1 DB_NAME=guestbook DB_USER=guestbook
export DB_PORT="$(docker port "$container" 3306/tcp | awk -F: 'NR==1 {print $NF}')"
bash scripts/check.sh
