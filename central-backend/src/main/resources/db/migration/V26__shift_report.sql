CREATE TABLE shift_report_schedule (
    id              UUID PRIMARY KEY,
    site_id         VARCHAR(64)  NOT NULL,
    line_id         VARCHAR(64)  NOT NULL,
    name            VARCHAR(128) NOT NULL,
    local_start     TIME         NOT NULL,
    local_end       TIME         NOT NULL,
    weekday_mask    SMALLINT     NOT NULL,
    enabled         BOOLEAN      NOT NULL,
    owner_actor_id  VARCHAR(255) NOT NULL,
    created_at      TIMESTAMPTZ  NOT NULL,
    updated_at      TIMESTAMPTZ  NOT NULL,
    CONSTRAINT ck_shift_report_schedule_weekday_mask CHECK (weekday_mask BETWEEN 1 AND 127),
    CONSTRAINT ck_shift_report_schedule_times CHECK (local_start IS DISTINCT FROM local_end),
    CONSTRAINT uq_shift_report_schedule_scope_name UNIQUE (site_id, line_id, name)
);

CREATE TABLE shift_report_recipient (
    id           UUID PRIMARY KEY,
    schedule_id  UUID         NOT NULL REFERENCES shift_report_schedule (id) ON DELETE CASCADE,
    email        VARCHAR(320) NOT NULL,
    enabled      BOOLEAN      NOT NULL,
    created_at   TIMESTAMPTZ  NOT NULL
);

CREATE TABLE shift_report_run (
    id                   UUID PRIMARY KEY,
    schedule_id          UUID         NOT NULL,
    site_id              VARCHAR(64)  NOT NULL,
    line_id              VARCHAR(64)  NOT NULL,
    shift_window_start   TIMESTAMPTZ  NOT NULL,
    shift_window_end     TIMESTAMPTZ  NOT NULL,
    status               VARCHAR(32)  NOT NULL,
    claim_epoch          BIGINT       NOT NULL DEFAULT 1,
    ai_status            VARCHAR(32)  NOT NULL,
    ai_error_code        VARCHAR(64),
    snapshot_json        JSONB,
    ai_json              JSONB,
    claim_expires_at     TIMESTAMPTZ  NOT NULL,
    created_at           TIMESTAMPTZ  NOT NULL,
    updated_at           TIMESTAMPTZ  NOT NULL,
    CONSTRAINT uq_shift_report_run_window UNIQUE (schedule_id, shift_window_start, shift_window_end),
    CONSTRAINT ck_shift_report_run_status CHECK (status IN ('CLAIMED', 'DISPATCHING', 'SENT', 'FAILED')),
    CONSTRAINT ck_shift_report_run_ai_status CHECK (ai_status IN ('PENDING', 'SKIPPED', 'OK', 'UNAVAILABLE', 'FAILED')),
    CONSTRAINT ck_shift_report_run_claim_epoch CHECK (claim_epoch >= 1)
);

CREATE TABLE shift_report_delivery (
    id               UUID PRIMARY KEY,
    run_id           UUID         NOT NULL,
    attempt_no       BIGINT       NOT NULL,
    recipient_email  VARCHAR(320) NOT NULL,
    outcome          VARCHAR(32)  NOT NULL,
    detail           TEXT,
    payload_sha256   VARCHAR(64),
    attempted_at     TIMESTAMPTZ  NOT NULL,
    CONSTRAINT ck_shift_report_delivery_outcome CHECK (outcome IN ('SENT', 'SMTP_FAILED'))
);

CREATE INDEX idx_shift_report_schedule_scope ON shift_report_schedule (site_id, line_id) WHERE enabled = true;
CREATE INDEX idx_shift_report_recipient_schedule ON shift_report_recipient (schedule_id);
CREATE UNIQUE INDEX uq_shift_report_recipient_email ON shift_report_recipient (schedule_id, lower(email));
CREATE INDEX idx_shift_report_run_schedule ON shift_report_run (schedule_id, shift_window_end DESC);
CREATE INDEX idx_shift_report_delivery_run ON shift_report_delivery (run_id);

CREATE UNIQUE INDEX uq_shift_report_delivery_sent
    ON shift_report_delivery (run_id, lower(recipient_email))
    WHERE outcome = 'SENT';

CREATE OR REPLACE FUNCTION shift_report_delivery_append_only_guard()
RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'shift_report_delivery is append-only; % is forbidden', TG_OP
        USING ERRCODE = '55000';
END;
$$;

CREATE TRIGGER trg_shift_report_delivery_append_only
    BEFORE UPDATE OR DELETE ON shift_report_delivery
    FOR EACH ROW EXECUTE FUNCTION shift_report_delivery_append_only_guard();

CREATE OR REPLACE FUNCTION shift_report_run_identity_guard()
RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP = 'DELETE' THEN
        RAISE EXCEPTION 'shift_report_run rows may not be deleted' USING ERRCODE = '55000';
    END IF;

    IF OLD.status = 'SENT' THEN
        RAISE EXCEPTION 'shift_report_run is immutable after SENT' USING ERRCODE = '55000';
    END IF;

    IF NEW.id IS DISTINCT FROM OLD.id
        OR NEW.schedule_id IS DISTINCT FROM OLD.schedule_id
        OR NEW.site_id IS DISTINCT FROM OLD.site_id
        OR NEW.line_id IS DISTINCT FROM OLD.line_id
        OR NEW.shift_window_start IS DISTINCT FROM OLD.shift_window_start
        OR NEW.shift_window_end IS DISTINCT FROM OLD.shift_window_end
        OR NEW.created_at IS DISTINCT FROM OLD.created_at THEN
        RAISE EXCEPTION 'shift_report_run identity columns are immutable';
    END IF;

    IF NEW.claim_epoch < OLD.claim_epoch THEN
        RAISE EXCEPTION 'shift_report_run claim_epoch may not decrease';
    END IF;

    IF OLD.snapshot_json IS NOT NULL THEN
        IF NEW.snapshot_json IS DISTINCT FROM OLD.snapshot_json
            OR NEW.ai_status IS DISTINCT FROM OLD.ai_status
            OR NEW.ai_error_code IS DISTINCT FROM OLD.ai_error_code
            OR NEW.ai_json IS DISTINCT FROM OLD.ai_json THEN
            RAISE EXCEPTION 'shift_report_run snapshot and AI columns are frozen after dispatch';
        END IF;
    ELSIF OLD.snapshot_json IS NULL AND NEW.snapshot_json IS NOT NULL THEN
        IF OLD.status <> 'CLAIMED' OR NEW.status <> 'DISPATCHING' THEN
            RAISE EXCEPTION 'snapshot_json may only be set on CLAIMED to DISPATCHING transition';
        END IF;
    END IF;

    RETURN NEW;
END;
$$;

CREATE TRIGGER trg_shift_report_run_identity
    BEFORE UPDATE OR DELETE ON shift_report_run
    FOR EACH ROW EXECUTE FUNCTION shift_report_run_identity_guard();