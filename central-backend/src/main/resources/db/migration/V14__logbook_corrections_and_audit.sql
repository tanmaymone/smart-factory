-- M5.6: Admin-approved reading corrections, operator-supervisor assignments, and append-only logbook audit events

-- reading_id intentionally has NO FK to logbook_reading so physical DELETE preserves full request & audit history.
CREATE TABLE logbook_correction_request (
    id                      UUID             PRIMARY KEY,
    reading_id              UUID             NOT NULL,
    site_id                 VARCHAR(64)      NOT NULL,
    line_id                 VARCHAR(64)      NOT NULL,
    action                  VARCHAR(16)      NOT NULL,
    proposed_value_text     VARCHAR(255),
    proposed_value_numeric  DOUBLE PRECISION,
    reason                  TEXT             NOT NULL,
    requested_by            VARCHAR(255)     NOT NULL,
    requested_at            TIMESTAMPTZ      NOT NULL,
    status                  VARCHAR(16)      NOT NULL DEFAULT 'PENDING',
    reviewed_by             VARCHAR(255),
    reviewed_at             TIMESTAMPTZ,
    review_note             TEXT,
    CONSTRAINT ck_logbook_corr_req_action
        CHECK (action IN ('UPDATE', 'DELETE')),
    CONSTRAINT ck_logbook_corr_req_status
        CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED')),
    CONSTRAINT ck_logbook_corr_req_proposed_value
        CHECK (
            (action = 'DELETE' AND proposed_value_text IS NULL AND proposed_value_numeric IS NULL)
            OR (action = 'UPDATE' AND proposed_value_text IS NOT NULL AND length(btrim(proposed_value_text)) > 0)
        ),
    CONSTRAINT ck_logbook_corr_req_proposed_numeric_finite
        CHECK (
            proposed_value_numeric IS NULL
            OR (
                proposed_value_numeric <> 'NaN'::double precision
                AND proposed_value_numeric <> 'Infinity'::double precision
                AND proposed_value_numeric <> '-Infinity'::double precision
            )
        ),
    CONSTRAINT ck_logbook_corr_req_reason_nonblank
        CHECK (length(btrim(reason)) > 0),
    CONSTRAINT ck_logbook_corr_req_no_self_review
        CHECK (reviewed_by IS NULL OR reviewed_by <> requested_by),
    CONSTRAINT ck_logbook_corr_req_review_consistency
        CHECK (
            (status = 'PENDING' AND reviewed_by IS NULL AND reviewed_at IS NULL)
            OR (status IN ('APPROVED', 'REJECTED') AND reviewed_by IS NOT NULL AND reviewed_at IS NOT NULL)
        )
);

CREATE UNIQUE INDEX uq_pending_correction_per_reading
    ON logbook_correction_request (reading_id)
    WHERE status = 'PENDING';

CREATE INDEX idx_logbook_corr_req_status_requested
    ON logbook_correction_request (status, requested_at DESC, id DESC);

CREATE INDEX idx_logbook_corr_req_site_status_requested
    ON logbook_correction_request (site_id, status, requested_at DESC, id DESC);

CREATE INDEX idx_logbook_corr_req_reading_requested
    ON logbook_correction_request (reading_id, requested_at DESC, id DESC);

CREATE TABLE logbook_operator_supervisor (
    operator_actor_id   VARCHAR(255) NOT NULL,
    supervisor_actor_id VARCHAR(255) NOT NULL,
    site_id             VARCHAR(64)  NOT NULL,
    assigned_by         VARCHAR(255) NOT NULL,
    assigned_at         TIMESTAMPTZ  NOT NULL,
    CONSTRAINT pk_logbook_operator_supervisor
        PRIMARY KEY (operator_actor_id, supervisor_actor_id, site_id),
    CONSTRAINT fk_logbook_op_sup_operator
        FOREIGN KEY (operator_actor_id) REFERENCES actors (actor_id) ON DELETE CASCADE,
    CONSTRAINT fk_logbook_op_sup_supervisor
        FOREIGN KEY (supervisor_actor_id) REFERENCES actors (actor_id) ON DELETE CASCADE,
    CONSTRAINT fk_logbook_op_sup_site
        FOREIGN KEY (site_id) REFERENCES sites (id) ON DELETE CASCADE,
    CONSTRAINT ck_logbook_op_sup_distinct
        CHECK (operator_actor_id <> supervisor_actor_id)
);

CREATE INDEX idx_logbook_op_sup_supervisor_site
    ON logbook_operator_supervisor (supervisor_actor_id, site_id);

CREATE INDEX idx_logbook_op_sup_site_assigned
    ON logbook_operator_supervisor (site_id, assigned_at DESC);

-- Append-only logbook audit stream (written and queried via explicit JDBC; no Envers).
CREATE TABLE logbook_audit_events (
    id           UUID         PRIMARY KEY,
    kind         VARCHAR(32)  NOT NULL,
    action       VARCHAR(32)  NOT NULL,
    site_id      VARCHAR(64),
    line_id      VARCHAR(64),
    entity_id    VARCHAR(128) NOT NULL,
    actor_id     VARCHAR(255) NOT NULL,
    summary      VARCHAR(512) NOT NULL,
    details_json TEXT,
    occurred_at  TIMESTAMPTZ  NOT NULL,
    CONSTRAINT ck_logbook_audit_kind
        CHECK (kind IN (
            'area',
            'equipment',
            'parameter',
            'assignment',
            'field_credential',
            'correction_requested',
            'correction_approved',
            'correction_rejected'
        )),
    CONSTRAINT ck_logbook_audit_summary_nonblank
        CHECK (length(btrim(summary)) > 0)
);

CREATE INDEX idx_logbook_audit_occurred
    ON logbook_audit_events (occurred_at DESC, id DESC);

CREATE INDEX idx_logbook_audit_kind_occurred
    ON logbook_audit_events (kind, occurred_at DESC, id DESC);

CREATE INDEX idx_logbook_audit_site_occurred
    ON logbook_audit_events (site_id, occurred_at DESC, id DESC)
    WHERE site_id IS NOT NULL;

CREATE OR REPLACE FUNCTION logbook_audit_events_append_only_guard()
RETURNS trigger
LANGUAGE plpgsql
AS $$
BEGIN
    RAISE EXCEPTION 'logbook_audit_events is append-only; % is forbidden', TG_OP
        USING ERRCODE = '55000';
END;
$$;

CREATE TRIGGER trg_logbook_audit_events_append_only
    BEFORE UPDATE OR DELETE ON logbook_audit_events
    FOR EACH ROW
    EXECUTE FUNCTION logbook_audit_events_append_only_guard();