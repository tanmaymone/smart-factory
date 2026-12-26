-- M5.9: Unregistered (ad-hoc) round parameters on existing logbook_equipment

ALTER TABLE logbook_reading
    ALTER COLUMN parameter_id DROP NOT NULL;

ALTER TABLE logbook_reading
    ADD COLUMN adhoc_name VARCHAR(128),
    ADD COLUMN adhoc_unit VARCHAR(64);

ALTER TABLE logbook_reading
    DROP CONSTRAINT uq_logbook_reading_idempotency_param;

ALTER TABLE logbook_reading
    ADD COLUMN parameter_identity TEXT GENERATED ALWAYS AS (
        CASE
            WHEN parameter_id IS NOT NULL THEN 'p:' || parameter_id::text
            ELSE 'a:' || lower(btrim(adhoc_name))
        END
    ) STORED NOT NULL;

ALTER TABLE logbook_reading
    ADD CONSTRAINT uq_logbook_reading_idempotency_identity
        UNIQUE (idempotency_key, parameter_identity);

ALTER TABLE logbook_reading
    ADD CONSTRAINT ck_logbook_reading_parameter_xor
        CHECK (
            (
                parameter_id IS NOT NULL
                AND adhoc_name IS NULL
                AND adhoc_unit IS NULL
            )
            OR (
                parameter_id IS NULL
                AND adhoc_name IS NOT NULL
                AND length(btrim(adhoc_name)) BETWEEN 1 AND 128
                AND (
                    adhoc_unit IS NULL
                    OR length(btrim(adhoc_unit)) BETWEEN 1 AND 64
                )
            )
        );

CREATE INDEX idx_logbook_reading_adhoc_latest
    ON logbook_reading (equipment_id, parameter_identity, recorded_at DESC)
    WHERE parameter_id IS NULL;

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
        OR NEW.adhoc_name IS DISTINCT FROM OLD.adhoc_name
        OR NEW.adhoc_unit IS DISTINCT FROM OLD.adhoc_unit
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

ALTER TABLE logbook_reading_correction
    ALTER COLUMN parameter_id DROP NOT NULL;

ALTER TABLE logbook_reading_correction
    ADD COLUMN adhoc_name VARCHAR(128),
    ADD COLUMN adhoc_unit VARCHAR(64);

ALTER TABLE logbook_reading_correction
    ADD CONSTRAINT ck_logbook_reading_correction_parameter_xor
        CHECK (
            (
                parameter_id IS NOT NULL
                AND adhoc_name IS NULL
                AND adhoc_unit IS NULL
            )
            OR (
                parameter_id IS NULL
                AND adhoc_name IS NOT NULL
                AND length(btrim(adhoc_name)) BETWEEN 1 AND 128
                AND (
                    adhoc_unit IS NULL
                    OR length(btrim(adhoc_unit)) BETWEEN 1 AND 64
                )
            )
        );