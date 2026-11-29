-- M4.5: Bound telemetry_history storage on resource-constrained hosts (Hetzner CX23: 40 GB disk).
-- Affects telemetry_history ONLY; relational tables and command_audit_logs are never touched.

SELECT set_chunk_time_interval('telemetry_history', INTERVAL '1 day');

ALTER TABLE telemetry_history SET (
    timescaledb.compress,
    timescaledb.compress_segmentby = 'site_id, line_id, tag_code',
    timescaledb.compress_orderby = 'time DESC'
);

SELECT add_compression_policy(
    'telemetry_history',
    compress_after => INTERVAL '7 days',
    schedule_interval => INTERVAL '12 hours',
    if_not_exists => true
);

SELECT add_retention_policy(
    'telemetry_history',
    drop_after => INTERVAL '90 days',
    schedule_interval => INTERVAL '1 day',
    if_not_exists => true
);