ALTER TABLE tag_mappings
    ADD COLUMN critical BOOLEAN NOT NULL DEFAULT false;

CREATE TABLE critical_write_request (
    id                         UUID         PRIMARY KEY,
    site_id                    VARCHAR(64)  NOT NULL,
    line_id                    VARCHAR(64)  NOT NULL,
    tag_id                     UUID         NOT NULL,
    tag_code                   VARCHAR(128) NOT NULL,
    requested_value            VARCHAR(255) NOT NULL,
    previous_value             VARCHAR(255),
    reason                     TEXT         NOT NULL,
    requested_by               VARCHAR(255) NOT NULL,
    requested_at               TIMESTAMPTZ  NOT NULL,
    expires_at                 TIMESTAMPTZ  NOT NULL,
    status                     VARCHAR(32)  NOT NULL DEFAULT 'PENDING',
    reviewed_by                VARCHAR(255),
    reviewed_at                TIMESTAMPTZ,
    review_note                TEXT,
    command_id                 UUID,
    origin_type                VARCHAR(32)  NOT NULL DEFAULT 'OPERATOR',
    batch_run_id               UUID,
    recipe_rule_id             UUID,
    proposal_id                UUID,
    ai_suggestion_id           UUID,
    ai_suggestion_action_index INTEGER,
    CONSTRAINT fk_critical_write_command
        FOREIGN KEY (command_id) REFERENCES command_audit_logs (command_id) ON DELETE RESTRICT,
    CONSTRAINT ck_critical_write_status
        CHECK (status IN (
            'PENDING', 'APPROVED', 'REJECTED',
            'REJECTED_VALIDATION', 'REJECTED_INTERLOCK', 'EXPIRED')),
    CONSTRAINT ck_critical_write_origin
        CHECK (origin_type IN ('OPERATOR', 'RECIPE_PROPOSED', 'RECIPE_AUTO', 'AI_ASSISTED')),
    CONSTRAINT ck_critical_write_no_self_review
        CHECK (reviewed_by IS NULL OR reviewed_by <> requested_by),
    CONSTRAINT ck_critical_write_review_shape
        CHECK (
            (status = 'PENDING'
                AND reviewed_by IS NULL AND reviewed_at IS NULL
                AND command_id IS NULL AND review_note IS NULL)
            OR (status = 'EXPIRED'
                AND reviewed_by IS NULL AND command_id IS NULL)
            OR (status = 'REJECTED'
                AND reviewed_by IS NOT NULL AND reviewed_at IS NOT NULL
                AND command_id IS NULL
                AND review_note IS NOT NULL AND btrim(review_note) <> '')
            OR (status = 'APPROVED'
                AND reviewed_by IS NOT NULL AND reviewed_at IS NOT NULL
                AND command_id IS NOT NULL)
            OR (status IN ('REJECTED_VALIDATION', 'REJECTED_INTERLOCK')
                AND reviewed_by IS NOT NULL AND reviewed_at IS NOT NULL
                AND command_id IS NOT NULL)
        )
);

CREATE UNIQUE INDEX uq_critical_write_pending_tag
    ON critical_write_request (site_id, line_id, tag_code)
    WHERE status = 'PENDING';

CREATE INDEX idx_critical_write_queue
    ON critical_write_request (site_id, line_id, requested_at DESC);

ALTER TABLE recipe_rule_execution_log
    DROP CONSTRAINT ck_recipe_exec_log_outcome;

ALTER TABLE recipe_rule_execution_log
    ADD CONSTRAINT ck_recipe_exec_log_outcome
        CHECK (outcome IN (
            'SHADOW_MATCHED', 'ALERT_EMITTED', 'PROPOSAL_CREATED', 'PROPOSAL_DEDUPLICATED',
            'DOWNGRADED_TO_PROPOSAL', 'SKIPPED_IN_FLIGHT', 'BLOCKED_STEP_LIMIT', 'BLOCKED_RATE_CAP',
            'BLOCKED_CIRCUIT_OPEN', 'BLOCKED_SIGNAL_INVALID', 'AUTO_DISPATCHED', 'AUTO_REJECTED_COMMAND',
            'BLOCKED_CRITICAL_TAG'));