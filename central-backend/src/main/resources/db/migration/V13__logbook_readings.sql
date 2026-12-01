-- M5.2: Round readings, append-only correction history, and transaction-local immutability triggers

CREATE TABLE logbook_reading (
    id                  UUID             PRIMARY KEY,
    site_id             VARCHAR(64)      NOT NULL,
    line_id             VARCHAR(64)      NOT NULL,
    equipment_id        UUID             NOT NULL,
    parameter_id        UUID             NOT NULL,
    value_text          VARCHAR(255)     NOT NULL,
    value_numeric       DOUBLE PRECISION,
    recorded_by         VARCHAR(255)     NOT NULL,
    recorded_at         TIMESTAMPTZ      NOT NULL,
    client_captured_at  TIMESTAMPTZ,
    evidence_object_key VARCHAR(512),
    updated_by          VARCHAR(255),
    idempotency_key     VARCHAR(128)     NOT NULL,
    CONSTRAINT fk_logbook_reading_line
        FOREIGN KEY (site_id, line_id) REFERENCES lines (site_id, id) ON DELETE RESTRICT,
    CONSTRAINT fk_logbook_reading_equipment
        FOREIGN KEY (equipment_id) REFERENCES logbook_equipment (id) ON DELETE RESTRICT,
    CONSTRAINT fk_logbook_reading_parameter
        FOREIGN KEY (parameter_id) REFERENCES logbook_parameter (id) ON DELETE RESTRICT,
    CONSTRAINT uq_logbook_reading_idempotency_param
        UNIQUE (idempotency_key, parameter_id),
    CONSTRAINT ck_logbook_reading_value_text_nonblank
        CHECK (length(btrim(value_text)) > 0),
    CONSTRAINT ck_logbook_reading_value_numeric_finite
        CHECK (
            value_numeric IS NULL
            OR (
                value_numeric <> 'NaN'::double precision
                AND value_numeric <> 'Infinity'::double precision
                AND value_numeric <> '-Infinity'::double precision
            )
        )
);

CREATE INDEX idx_logbook_reading_parameter_recorded
    ON logbook_reading (parameter_id, recorded_at DESC);

CREATE INDEX idx_logbook_reading_equipment_recorded
    ON logbook_reading (equipment_id, recorded_at DESC);

CREATE INDEX idx_logbook_reading_site_line_recorded
    ON logbook_reading (site_id, line_id, recorded_at DESC);

-- Append-only correction history: reading_id intentionally has NO FK to logbook_reading
-- so M5.6 physical DELETE preserves full audit trace.
CREATE TABLE logbook_reading_correction (
    id                  UUID             PRIMARY KEY,
    reading_id          UUID             NOT NULL,
    action              VARCHAR(16)      NOT NULL,
    request_id          UUID             NOT NULL,
    equipment_id        UUID             NOT NULL,
    parameter_id        UUID             NOT NULL,
    recorded_by         VARCHAR(255)     NOT NULL,
    recorded_at         TIMESTAMPTZ      NOT NULL,
    prior_value_text    VARCHAR(255)     NOT NULL,
    prior_value_numeric DOUBLE PRECISION,
    new_value_text      VARCHAR(255),
    new_value_numeric   DOUBLE PRECISION,
    evidence_object_key VARCHAR(512),
    corrected_by        VARCHAR(255)     NOT NULL,
    corrected_at        TIMESTAMPTZ      NOT NULL,
    CONSTRAINT ck_logbook_reading_correction_action
        CHECK (action IN ('UPDATE', 'DELETE')),
    CONSTRAINT ck_logbook_reading_correction_new_value
        CHECK (
            (action = 'DELETE' AND new_value_text IS NULL AND new_value_numeric IS NULL)
            OR (action = 'UPDATE' AND new_value_text IS NOT NULL AND length(btrim(new_value_text)) > 0)
        )
);

CREATE INDEX idx_logbook_reading_correction_reading
    ON logbook_reading_correction (reading_id, corrected_at DESC);

CREATE INDEX idx_logbook_reading_correction_request
    ON logbook_reading_correction (request_id);

CREATE OR REPLACE FUNCTION logbook_reading_immutable_guard()
RETURNS trigger
LANGUAGE plpgsql
AS $$
BEGIN
    IF coalesce(current_setting('stationshift.reading_correction', true), '') <> 'on' THEN
        RAISE EXCEPTION 'logbook_reading is immutable; % requires transaction-local stationshift.reading_correction = on', TG_OP
            USING ERRCODE = '55000';
    END IF;

    IF TG_OP = 'DELETE' THEN
        RETURN OLD;
    END IF;

    IF NEW.id IS DISTINCT FROM OLD.id
        OR NEW.site_id IS DISTINCT FROM OLD.site_id
        OR NEW.line_id IS DISTINCT FROM OLD.line_id
        OR NEW.equipment_id IS DISTINCT FROM OLD.equipment_id
        OR NEW.parameter_id IS DISTINCT FROM OLD.parameter_id
        OR NEW.recorded_by IS DISTINCT FROM OLD.recorded_by
        OR NEW.recorded_at IS DISTINCT FROM OLD.recorded_at
        OR NEW.client_captured_at IS DISTINCT FROM OLD.client_captured_at
        OR NEW.evidence_object_key IS DISTINCT FROM OLD.evidence_object_key
        OR NEW.idempotency_key IS DISTINCT FROM OLD.idempotency_key THEN
        RAISE EXCEPTION 'logbook_reading immutable columns cannot be modified during correction'
            USING ERRCODE = '55000';
    END IF;

    RETURN NEW;
END;
$$;

CREATE TRIGGER trg_logbook_reading_immutable
    BEFORE UPDATE OR DELETE ON logbook_reading
    FOR EACH ROW
    EXECUTE FUNCTION logbook_reading_immutable_guard();

CREATE OR REPLACE FUNCTION logbook_reading_correction_append_only_guard()
RETURNS trigger
LANGUAGE plpgsql
AS $$
BEGIN
    RAISE EXCEPTION 'logbook_reading_correction is append-only; % is forbidden', TG_OP
        USING ERRCODE = '55000';
END;
$$;

CREATE TRIGGER trg_logbook_reading_correction_append_only
    BEFORE UPDATE OR DELETE ON logbook_reading_correction
    FOR EACH ROW
    EXECUTE FUNCTION logbook_reading_correction_append_only_guard();