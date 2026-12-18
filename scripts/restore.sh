#!/usr/bin/env bash
set -euo pipefail

case "$(uname -s)" in
  MINGW*|MSYS*) export MSYS_NO_PATHCONV=1 ;;
esac

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
ENV_FILE="${ENV_FILE:-$ROOT/.env.production}"
COMPOSE_FILE="${COMPOSE_FILE:-$ROOT/docker-compose.prod.yml}"

if [[ $# -lt 2 ]]; then
  echo "Usage: RESTORE_CONFIRM=YES $0 <mysql-backup.sql.gz> <uploads-backup.tar.gz>" >&2
  echo "Set RESTORE_CONFIRM=YES to overwrite the target database." >&2
  exit 2
fi

database_file="$1"
uploads_file="$2"
if [[ ! -f "$database_file" || ! -f "$uploads_file" ]]; then
  echo "Both backup files must exist." >&2
  exit 1
fi
if [[ "${RESTORE_CONFIRM:-}" != "YES" ]]; then
  echo "Set RESTORE_CONFIRM=YES after verifying the target environment." >&2
  exit 1
fi
if [[ ! -f "$ENV_FILE" ]]; then
  echo "Missing environment file: $ENV_FILE" >&2
  exit 1
fi

compose=(docker compose --env-file "$ENV_FILE" -f "$COMPOSE_FILE")
"${compose[@]}" up -d mysql algorithm backend

echo "Restoring MySQL database. Existing rows with matching keys will be replaced."
gzip -dc "$database_file" | "${compose[@]}" exec -T mysql sh -c \
  'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" exec mysql -uroot --default-character-set=utf8mb4 "$MYSQL_DATABASE"'

echo "Restoring uploaded images into /app/uploads."
gzip -dc "$uploads_file" | "${compose[@]}" exec -T backend sh -c 'mkdir -p /app/uploads && tar -C /app/uploads -xzf -'

echo "Restore completed. Run scripts/backend_smoke.py after verifying data."
