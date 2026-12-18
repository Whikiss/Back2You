#!/usr/bin/env bash
set -euo pipefail

case "$(uname -s)" in
  MINGW*|MSYS*) export MSYS_NO_PATHCONV=1 ;;
esac

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
ENV_FILE="${ENV_FILE:-$ROOT/.env.production}"
COMPOSE_FILE="${COMPOSE_FILE:-$ROOT/docker-compose.prod.yml}"
BACKUP_DIR="${BACKUP_DIR:-$ROOT/backups}"
RETENTION_DAYS="${BACKUP_RETENTION_DAYS:-14}"
STAMP="$(date -u +%Y%m%dT%H%M%SZ)"

if [[ ! -f "$ENV_FILE" ]]; then
  echo "Missing environment file: $ENV_FILE" >&2
  exit 1
fi

umask 077
mkdir -p "$BACKUP_DIR"
compose=(docker compose --env-file "$ENV_FILE" -f "$COMPOSE_FILE")

database_tmp="$BACKUP_DIR/.mysql-$STAMP.sql.gz.tmp"
database_file="$BACKUP_DIR/mysql-$STAMP.sql.gz"
uploads_tmp="$BACKUP_DIR/.uploads-$STAMP.tar.gz.tmp"
uploads_file="$BACKUP_DIR/uploads-$STAMP.tar.gz"
trap 'rm -f "$database_tmp" "$uploads_tmp"' EXIT

"${compose[@]}" exec -T mysql sh -c \
  'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" exec mysqldump -uroot --single-transaction --routines --triggers --events --default-character-set=utf8mb4 "$MYSQL_DATABASE"' \
  | gzip -9 > "$database_tmp"
mv "$database_tmp" "$database_file"

"${compose[@]}" exec -T backend tar -C /app/uploads -czf - . \
  | cat > "$uploads_tmp"
mv "$uploads_tmp" "$uploads_file"

(cd "$BACKUP_DIR" && sha256sum "mysql-$STAMP.sql.gz" "uploads-$STAMP.tar.gz" > "sha256-$STAMP.txt")
find "$BACKUP_DIR" -maxdepth 1 -type f \( -name 'mysql-*.sql.gz' -o -name 'uploads-*.tar.gz' -o -name 'sha256-*.txt' \) \
  -mtime +"$RETENTION_DAYS" -delete

echo "Database backup: $database_file"
echo "Uploads backup:  $uploads_file"
