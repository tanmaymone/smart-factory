-- M6.2: Online derivative signal snapshots scoped to batch runs (never written to telemetry_history)

CREATE TABLE batch_signal_metrics (
    id              UUID             PRIMARY KEY,
    batch_run_id    UUID             NOT NULL,
    site_id         VARCHAR(64)      NOT NULL,
    line_id         VARCHAR(64)      NOT NULL,
    tag_code        VARCHAR(128)     NOT NULL,
    captured_at     TIMESTAMPTZ      NOT NULL,
    filtered_value  DOUBLE PRECISION,
    d1_value        DOUBLE PRECISION,
    d2_value        DOUBLE PRECISION,
    r2              DOUBLE PRECISION,
    sample_count    INTEGER          NOT NULL,
    window_sec      INTEGER          NOT NULL,
    valid           BOOLEAN          NOT NULL,
    CONSTRAINT fk_batch_signal_metrics_batch
        FOREIGN KEY (batch_run_id) REFERENCES batch_run (id) ON DELETE RESTRICT,
    CONSTRAINT ck_batch_signal_metrics_site_nonblank
        CHECK (length(btrim(site_id)) > 0),
    CONSTRAINT ck_batch_signal_metrics_line_nonblank
        CHECK (length(btrim(line_id)) > 0),
    CONSTRAINT ck_batch_signal_metrics_tag_nonblank
        CHECK (length(btrim(tag_code)) > 0),
    CONSTRAINT ck_batch_signal_metrics_sample_count_nonneg
        CHECK (sample_count >= 0),
    CONSTRAINT ck_batch_signal_metrics_window_sec_pos
        CHECK (window_sec > 0),
    CONSTRAINT ck_batch_signal_metrics_filtered_finite
        CHECK (filtered_value IS NULL OR (filtered_value <> 'NaN'::double precision AND filtered_value <> 'Infinity'::double precision AND filtered_value <> '-Infinity'::double precision)),
    CONSTRAINT ck_batch_signal_metrics_d1_finite
        CHECK (d1_value IS NULL OR (d1_value <> 'NaN'::double precision AND d1_value <> 'Infinity'::double precision AND d1_value <> '-Infinity'::double precision)),
    CONSTRAINT ck_batch_signal_metrics_d2_finite
        CHECK (d2_value IS NULL OR (d2_value <> 'NaN'::double precision AND d2_value <> 'Infinity'::double precision AND d2_value <> '-Infinity'::double precision)),
    CONSTRAINT ck_batch_signal_metrics_r2_bounds
        CHECK (r2 IS NULL OR (r2 <> 'NaN'::double precision AND r2 >= 0.0 AND r2 <= 1.0)),
    CONSTRAINT ck_batch_signal_metrics_valid_values
        CHECK (NOT valid OR (filtered_value IS NOT NULL AND d1_value IS NOT NULL AND r2 IS NOT NULL))
);

CREATE INDEX idx_batch_signal_metrics_batch_tag_time
    ON batch_signal_metrics (batch_run_id, tag_code, captured_at DESC);

CREATE INDEX idx_batch_signal_metrics_site_line_time
    ON batch_signal_metrics (site_id, line_id, captured_at DESC);

CREATE INDEX idx_batch_signal_metrics_captured_at
    ON batch_signal_metrics (captured_at);