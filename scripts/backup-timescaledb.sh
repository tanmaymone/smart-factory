#!/usr/bin/env bash
# CX23-safe TimescaleDB backup: compressed custom pg_dump with retention + disk guards.
set -euo pipefail

BACKUP_DIR="${BACKUP_DIR:-/var/backups/smart-factory}"
BACKUP_RETENTION_DAYS="${BACKUP_RETENTION_DAYS:-7}"
BACKUP_MIN_KEEP="${BACKUP_MIN_KEEP:-2}"
BACKUP_MIN_FREE_MB="${BACKUP_MIN_FREE_MB:-2048}"
BACKUP_MAX_DISK_USED_PCT="${BACKUP_MAX_DISK_USED_PCT:-75}"
POSTGRES_CONTAINER="${POSTGRES_CONTAINER:-smart-factory-timescaledb}"
POSTGRES_USER="${POSTGRES_USER:-smartfactory}"
POSTGRES_DB="${POSTGRES_DB:-smart_factory}"

mkdir -p "$BACKUP_DIR"
usage_pct="$(df -Pm "$BACKUP_DIR" | awk 'NR==2 {print $5}' | tr -d '%')"
free_mb="$(df -Pm "$BACKUP_DIR" | awk 'NR==2 {print $4}')"

if [[ "$usage_pct" -ge "$BACKUP_MAX_DISK_USED_PCT" ]]; then
  echo "ABORT backup: disk usage ${usage_pct}% >= ${BACKUP_MAX_DISK_USED_PCT}%" >&2
  exit 2
fi
if [[ "$free_mb" -lt "$BACKUP_MIN_FREE_MB" ]]; then
  echo "ABORT backup: free space ${free_mb}MB < ${BACKUP_MIN_FREE_MB}MB" >&2
  exit 2
fi

stamp="$(date -u +%Y%m%dT%H%M%SZ)"
tmp="$BACKUP_DIR/smart_factory_${stamp}.dump.tmp"
out="$BACKUP_DIR/smart_factory_${stamp}.dump"

docker exec -e PGPASSWORD="${POSTGRES_PASSWORD:-smartfactory}" "$POSTGRES_CONTAINER" \
  pg_dump -U "$POSTGRES_USER" -d "$POSTGRES_DB" -Fc -Z 6 --no-owner --no-privileges >"$tmp"

docker exec -i "$POSTGRES_CONTAINER" pg_restore --list <"$tmp" >/dev/null
mv -f "$tmp" "$out"
sha256sum "$out" >"${out}.sha256"

mapfile -t dumps < <(find "$BACKUP_DIR" -maxdepth 1 -name 'smart_factory_*.dump' -type f | sort)
while [[ "${#dumps[@]}" -gt "$BACKUP_MIN_KEEP" ]]; do
  oldest="${dumps[0]}"
  age_days=$(( ( $(date +%s) - $(date -r "$oldest" +%s) ) / 86400 ))
  if [[ "$age_days" -ge "$BACKUP_RETENTION_DAYS" ]]; then
  rm -f "$oldest" "${oldest}.sha256"
    dumps=("${dumps[@]:1}")
  else
    break
  fi
done

echo "Backup OK: $out"