-- M6.4: Per-phase multi-source feature summaries and admin-approved golden batch profiles

CREATE TABLE batch_phase_summary (
    id                      UUID             PRIMARY KEY,
    batch_run_id            UUID             NOT NULL,
    recipe_version_id       UUID             NOT NULL,
    phase_id                UUID             NOT NULL,
    site_id                 VARCHAR(64)      NOT NULL,
    line_id                 VARCHAR(64)      NOT NULL,
    phase_code              VARCHAR(64)      NOT NULL,
    sequence_order          INTEGER          NOT NULL,
    extraction_status       VARCHAR(16)      NOT NULL,
    window_start            TIMESTAMPTZ      NOT NULL,
    window_end              TIMESTAMPTZ      NOT NULL,
    duration_sec            DOUBLE PRECISION NOT NULL,
    telemetry_stats_jsonb   JSONB            NOT NULL DEFAULT '{}'::jsonb,
    command_stats_jsonb     JSONB            NOT NULL DEFAULT '{}'::jsonb,
    logbook_snapshot_jsonb  JSONB            NOT NULL DEFAULT '[]'::jsonb,
    logbook_reading_count   INTEGER          NOT NULL DEFAULT 0,
    logbook_truncated       BOOLEAN          NOT NULL DEFAULT FALSE,
    extracted_at            TIMESTAMPTZ      NOT NULL,
    finalized_at            TIMESTAMPTZ,
    CONSTRAINT fk_batch_phase_summary_batch
        FOREIGN KEY (batch_run_id) REFERENCES batch_run (id) ON DELETE RESTRICT,
    CONSTRAINT fk_batch_phase_summary_version
        FOREIGN KEY (recipe_version_id) REFERENCES recipe_version (id) ON DELETE RESTRICT,
    CONSTRAINT fk_batch_phase_summary_phase_version
        FOREIGN KEY (recipe_version_id, phase_id)
        REFERENCES recipe_phase (recipe_version_id, id) ON DELETE RESTRICT,
    CONSTRAINT fk_batch_phase_summary_line
        FOREIGN KEY (site_id, line_id) REFERENCES lines (site_id, id) ON DELETE RESTRICT,
    CONSTRAINT uq_batch_phase_summary_batch_phase
        UNIQUE (batch_run_id, phase_id),
    CONSTRAINT ck_batch_phase_summary_phase_code
        CHECK (length(btrim(phase_code)) > 0),
    CONSTRAINT ck_batch_phase_summary_seq_pos
        CHECK (sequence_order >= 1),
    CONSTRAINT ck_batch_phase_summary_status
        CHECK (extraction_status IN ('IN_PROGRESS', 'FINALIZED')),
    CONSTRAINT ck_batch_phase_summary_window_order
        CHECK (window_end >= window_start),
    CONSTRAINT ck_batch_phase_summary_duration_finite
        CHECK (
            duration_sec >= 0
            AND duration_sec <> 'NaN'::double precision
            AND duration_sec <> 'Infinity'::double precision
            AND duration_sec <> '-Infinity'::double precision
        ),
    CONSTRAINT ck_batch_phase_summary_jsonb_types
        CHECK (
            jsonb_typeof(telemetry_stats_jsonb) = 'object'
            AND jsonb_typeof(command_stats_jsonb) = 'object'
            AND jsonb_typeof(logbook_snapshot_jsonb) = 'array'
        ),
    CONSTRAINT ck_batch_phase_summary_logbook_count
        CHECK (logbook_reading_count >= 0),
    CONSTRAINT ck_batch_phase_summary_finalized_consistency
        CHECK (
            (extraction_status = 'IN_PROGRESS' AND finalized_at IS NULL)
            OR (extraction_status = 'FINALIZED' AND finalized_at IS NOT NULL)
        )
);

CREATE INDEX idx_batch_phase_summary_batch_seq
    ON batch_phase_summary (batch_run_id, sequence_order ASC);

CREATE INDEX idx_batch_phase_summary_version_phase
    ON batch_phase_summary (recipe_version_id, phase_id);

CREATE INDEX idx_batch_phase_summary_site_line_extracted
    ON batch_phase_summary (site_id, line_id, extracted_at DESC);

CREATE TABLE golden_batch_profile (
    id                  UUID         PRIMARY KEY,
    recipe_version_id   UUID         NOT NULL,
    name                VARCHAR(128) NOT NULL,
    notes               TEXT,
    source_batch_ids    UUID[]       NOT NULL,
    envelopes_jsonb     JSONB        NOT NULL,
    approved_by         VARCHAR(255) NOT NULL,
    approved_at         TIMESTAMPTZ  NOT NULL,
    active              BOOLEAN      NOT NULL DEFAULT FALSE,
    updated_by          VARCHAR(255) NOT NULL,
    updated_at          TIMESTAMPTZ  NOT NULL,
    CONSTRAINT fk_golden_profile_recipe_version
        FOREIGN KEY (recipe_version_id) REFERENCES recipe_version (id) ON DELETE RESTRICT,
    CONSTRAINT fk_golden_profile_approved_by
        FOREIGN KEY (approved_by) REFERENCES actors (actor_id),
    CONSTRAINT fk_golden_profile_updated_by
        FOREIGN KEY (updated_by) REFERENCES actors (actor_id),
    CONSTRAINT uq_golden_profile_version_name
        UNIQUE (recipe_version_id, name),
    CONSTRAINT ck_golden_profile_name_nonblank
        CHECK (length(btrim(name)) > 0),
    CONSTRAINT ck_golden_profile_sources_nonempty
        CHECK (cardinality(source_batch_ids) >= 1),
    CONSTRAINT ck_golden_profile_envelopes_object
        CHECK (jsonb_typeof(envelopes_jsonb) = 'object'),
    CONSTRAINT ck_golden_profile_approved_by_nonblank
        CHECK (length(btrim(approved_by)) > 0),
    CONSTRAINT ck_golden_profile_updated_by_nonblank
        CHECK (length(btrim(updated_by)) > 0)
);

CREATE UNIQUE INDEX uq_golden_profile_active_per_version
    ON golden_batch_profile (recipe_version_id)
    WHERE active = TRUE;

CREATE INDEX idx_golden_profile_version_approved
    ON golden_batch_profile (recipe_version_id, approved_at DESC, id DESC);