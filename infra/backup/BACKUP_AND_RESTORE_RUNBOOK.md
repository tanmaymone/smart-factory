# TimescaleDB Backup & Restore (M4.5)

## Backup

1. Ensure `docker compose -f docker-compose.cloud.yml` TimescaleDB container is running (`smart-factory-timescaledb`).
2. Set `POSTGRES_PASSWORD` if not using the default `smartfactory`.
3. Run `scripts/backup-timescaledb.sh` (or `scripts/Backup-TimescaleDb.ps1` on Windows).
4. Artifacts land in `BACKUP_DIR` (default `/var/backups/smart-factory`): `smart_factory_<UTC>.dump` + `.sha256`.

The script aborts when disk usage is ≥ `BACKUP_MAX_DISK_USED_PCT` (75%) or free space is below `BACKUP_MIN_FREE_MB` (2048).

## Restore (verification)

1. Pick a `.dump` file from `BACKUP_DIR`.
2. Run `scripts/restore-timescaledb.sh /path/to.dump smart_factory_restore_test`.
3. Verify row counts:
   - `telemetry_history` hypertable data present
   - `command_audit_logs` intact (DELETE still forbidden)
   - `timescaledb_information.jobs` shows compression + retention on `telemetry_history` only

## Production schedule

Install `infra/backup/smart-factory-backup.cron` on the CX23 host and point it at the deployed repo path.