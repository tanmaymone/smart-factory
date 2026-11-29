#!/usr/bin/env bash
# Restore a smart_factory custom-format dump into a target database (default: smart_factory_restore_test).
set -euo pipefail

DUMP_PATH="${1:?Usage: restore-timescaledb.sh <path-to.dump> [target_db]}"
TARGET_DB="${2:-smart_factory_restore_test}"
POSTGRES_CONTAINER="${POSTGRES_CONTAINER:-smart-factory-timescaledb}"
POSTGRES_USER="${POSTGRES_USER:-smartfactory}"
PGPASSWORD="${POSTGRES_PASSWORD:-smartfactory}"

if [[ -f "${DUMP_PATH}.sha256" ]]; then
  sha256sum -c "${DUMP_PATH}.sha256"
fi

docker exec -i "$POSTGRES_CONTAINER" pg_restore --list <"$DUMP_PATH" >/dev/null

docker exec -e PGPASSWORD="$PGPASSWORD" "$POSTGRES_CONTAINER" psql -U "$POSTGRES_USER" -d postgres -v ON_ERROR_STOP=1 \
  -c "DROP DATABASE IF EXISTS ${TARGET_DB}" \
  -c "CREATE DATABASE ${TARGET_DB}"

docker exec -e PGPASSWORD="$PGPASSWORD" "$POSTGRES_CONTAINER" psql -U "$POSTGRES_USER" -d "$TARGET_DB" -v ON_ERROR_STOP=1 \
  -c "CREATE EXTENSION IF NOT EXISTS timescaledb CASCADE" \
  -c "SELECT timescaledb_pre_restore()"

docker exec -i "$POSTGRES_CONTAINER" pg_restore --no-owner --no-privileges --exit-on-error \
  -U "$POSTGRES_USER" -d "$TARGET_DB" <"$DUMP_PATH"

docker exec -e PGPASSWORD="$PGPASSWORD" "$POSTGRES_CONTAINER" psql -U "$POSTGRES_USER" -d "$TARGET_DB" -v ON_ERROR_STOP=1 \
  -c "SELECT timescaledb_post_restore()"

echo "Restore OK into ${TARGET_DB}"