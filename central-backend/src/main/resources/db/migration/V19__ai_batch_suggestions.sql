-- M6.5: Advisory AI batch suggestions, guardrail pre-filter results, and operator disposition

CREATE TABLE ai_batch_suggestion (
    id                      UUID             PRIMARY KEY,
    batch_run_id            UUID             NOT NULL,
    phase_id                UUID             NOT NULL,
    site_id                 VARCHAR(64)      NOT NULL,
    line_id                 VARCHAR(64)      NOT NULL,
    trigger_type            VARCHAR(32)      NOT NULL,
    model_id                VARCHAR(128)     NOT NULL,
    prompt_version          VARCHAR(64)      NOT NULL,
    diagnostic_only         BOOLEAN          NOT NULL DEFAULT FALSE,
    context_snapshot_jsonb  JSONB            NOT NULL,
    summary_text            TEXT             NOT NULL,
    confidence_score        DOUBLE PRECISION,
    evidence_cited_jsonb    JSONB            NOT NULL DEFAULT '[]'::jsonb,
    proposed_actions_jsonb  JSONB            NOT NULL DEFAULT '[]'::jsonb,
    guardrail_status        VARCHAR(32)      NOT NULL,
    status                  VARCHAR(32)      NOT NULL DEFAULT 'PENDING',
    expires_at              TIMESTAMPTZ      NOT NULL,
    created_at              TIMESTAMPTZ      NOT NULL,
    command_id              UUID,
    reviewed_by             VARCHAR(255),
    reviewed_at             TIMESTAMPTZ,
    dismissal_reason        VARCHAR(32),
    review_note             TEXT,
    CONSTRAINT fk_ai_suggestion_batch
        FOREIGN KEY (batch_run_id) REFERENCES batch_run (id) ON DELETE RESTRICT,
    CONSTRAINT fk_ai_suggestion_phase
        FOREIGN KEY (phase_id) REFERENCES recipe_phase (id) ON DELETE RESTRICT,
    CONSTRAINT fk_ai_suggestion_line
        FOREIGN KEY (site_id, line_id) REFERENCES lines (site_id, id) ON DELETE RESTRICT,
    CONSTRAINT fk_ai_suggestion_command
        FOREIGN KEY (command_id) REFERENCES command_audit_logs (command_id) ON DELETE RESTRICT,
    CONSTRAINT fk_ai_suggestion_reviewed_by
        FOREIGN KEY (reviewed_by) REFERENCES actors (actor_id),
    CONSTRAINT ck_ai_suggestion_trigger_type
        CHECK (trigger_type IN ('ON_DEMAND', 'DRIFT_EVENT', 'RULE_ALERT')),
    CONSTRAINT ck_ai_suggestion_model_nonblank
        CHECK (length(btrim(model_id)) > 0),
    CONSTRAINT ck_ai_suggestion_prompt_version_nonblank
        CHECK (length(btrim(prompt_version)) > 0),
    CONSTRAINT ck_ai_suggestion_summary_nonblank
        CHECK (length(btrim(summary_text)) > 0),
    CONSTRAINT ck_ai_suggestion_confidence_range
        CHECK (
            confidence_score IS NULL
            OR (
                confidence_score >= 0.0
                AND confidence_score <= 1.0
                AND confidence_score <> 'NaN'::double precision
            )
        ),
    CONSTRAINT ck_ai_suggestion_jsonb_types
        CHECK (
            jsonb_typeof(context_snapshot_jsonb) = 'object'
            AND jsonb_typeof(evidence_cited_jsonb) = 'array'
            AND jsonb_typeof(proposed_actions_jsonb) = 'array'
        ),
    CONSTRAINT ck_ai_suggestion_guardrail_status
        CHECK (guardrail_status IN ('PASSED', 'PARTIAL_BLOCKED', 'BLOCKED_BY_GUARDRAIL', 'DIAGNOSTIC_ONLY')),
    CONSTRAINT ck_ai_suggestion_status
        CHECK (status IN ('PENDING', 'ACCEPTED', 'MODIFIED_ACCEPTED', 'REJECTED', 'EXPIRED')),
    CONSTRAINT ck_ai_suggestion_expires_after_created
        CHECK (expires_at > created_at),
    CONSTRAINT ck_ai_suggestion_dismissal_reason
        CHECK (
            dismissal_reason IS NULL
            OR dismissal_reason IN ('NOT_APPLICABLE', 'ALREADY_HANDLED', 'INCORRECT_DIAGNOSIS', 'SAFETY_CONCERN')
        ),
    CONSTRAINT ck_ai_suggestion_accepted_consistency
        CHECK (
            status NOT IN ('ACCEPTED', 'MODIFIED_ACCEPTED')
            OR (
                command_id IS NOT NULL
                AND reviewed_by IS NOT NULL
                AND reviewed_at IS NOT NULL
                AND dismissal_reason IS NULL
                AND guardrail_status IN ('PASSED', 'PARTIAL_BLOCKED')
            )
        ),
    CONSTRAINT ck_ai_suggestion_non_accepted_command
        CHECK (
            status NOT IN ('PENDING', 'REJECTED', 'EXPIRED')
            OR command_id IS NULL
        ),
    CONSTRAINT ck_ai_suggestion_rejected_consistency
        CHECK (
            (status = 'REJECTED' AND reviewed_by IS NOT NULL AND reviewed_at IS NOT NULL AND dismissal_reason IS NOT NULL)
            OR (status <> 'REJECTED' AND dismissal_reason IS NULL)
        ),
    CONSTRAINT ck_ai_suggestion_diagnostic_no_actions
        CHECK (NOT diagnostic_only OR guardrail_status = 'DIAGNOSTIC_ONLY')
);

CREATE INDEX idx_ai_suggestion_batch_created
    ON ai_batch_suggestion (batch_run_id, created_at DESC, id DESC);

CREATE INDEX idx_ai_suggestion_batch_status_created
    ON ai_batch_suggestion (batch_run_id, status, created_at DESC, id DESC);

CREATE INDEX idx_ai_suggestion_pending_expiry
    ON ai_batch_suggestion (expires_at ASC)
    WHERE status = 'PENDING';

CREATE UNIQUE INDEX uq_ai_suggestion_command_id
    ON ai_batch_suggestion (command_id)
    WHERE command_id IS NOT NULL;