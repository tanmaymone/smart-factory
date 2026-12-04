-- M6.3: Dual-mode recipe rules, proposals, execution log, command provenance

ALTER TABLE recipe_phase ADD CONSTRAINT uq_recipe_phase_version_id UNIQUE (recipe_version_id, id);

ALTER TABLE batch_run
    ADD COLUMN IF NOT EXISTS auto_command_armed_at TIMESTAMPTZ NULL,
    ADD COLUMN IF NOT EXISTS auto_command_arm_epoch BIGINT NOT NULL DEFAULT 0,
    ADD COLUMN IF NOT EXISTS auto_circuit_open BOOLEAN NOT NULL DEFAULT FALSE;

CREATE TABLE line_automation_policy (
    site_id             VARCHAR(64)  NOT NULL,
    line_id             VARCHAR(64)  NOT NULL,
    auto_command_enabled BOOLEAN     NOT NULL DEFAULT FALSE,
    updated_by          VARCHAR(255) NOT NULL,
    updated_at          TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT pk_line_automation_policy PRIMARY KEY (site_id, line_id),
    CONSTRAINT fk_line_automation_policy_line
        FOREIGN KEY (site_id, line_id) REFERENCES lines (site_id, id) ON DELETE CASCADE,
    CONSTRAINT fk_line_automation_policy_updated_by
        FOREIGN KEY (updated_by) REFERENCES actors (actor_id),
    CONSTRAINT ck_line_automation_policy_updated_by
        CHECK (length(btrim(updated_by)) > 0)
);

CREATE TABLE recipe_rule (
    id                          UUID             PRIMARY KEY,
    recipe_version_id           UUID             NOT NULL,
    phase_id                    UUID,
    rule_key                    VARCHAR(64)      NOT NULL,
    name                        VARCHAR(255)     NOT NULL,
    priority                    INTEGER          NOT NULL DEFAULT 100,
    execution_mode              VARCHAR(32)      NOT NULL,
    condition_jsonb             JSONB            NOT NULL,
    action_jsonb                JSONB            NOT NULL DEFAULT '{}'::jsonb,
    dwell_seconds               INTEGER          NOT NULL DEFAULT 0,
    cooldown_seconds            INTEGER          NOT NULL DEFAULT 0,
    max_delta_per_command       DOUBLE PRECISION,
    max_auto_commands_per_hour  INTEGER,
    max_auto_commands_per_batch INTEGER,
    owner_actor_id              VARCHAR(255)     NOT NULL,
    enabled                     BOOLEAN          NOT NULL DEFAULT TRUE,
    CONSTRAINT fk_recipe_rule_version
        FOREIGN KEY (recipe_version_id) REFERENCES recipe_version (id) ON DELETE CASCADE,
    CONSTRAINT fk_recipe_rule_owner
        FOREIGN KEY (owner_actor_id) REFERENCES actors (actor_id),
    CONSTRAINT fk_recipe_rule_phase_version
        FOREIGN KEY (recipe_version_id, phase_id) REFERENCES recipe_phase (recipe_version_id, id) ON DELETE CASCADE,
    CONSTRAINT uq_recipe_rule_version_key UNIQUE (recipe_version_id, rule_key),
    CONSTRAINT ck_recipe_rule_rule_key CHECK (length(btrim(rule_key)) > 0),
    CONSTRAINT ck_recipe_rule_name CHECK (length(btrim(name)) > 0),
    CONSTRAINT ck_recipe_rule_owner CHECK (length(btrim(owner_actor_id)) > 0),
    CONSTRAINT ck_recipe_rule_priority CHECK (priority >= 0),
    CONSTRAINT ck_recipe_rule_dwell CHECK (dwell_seconds >= 0),
    CONSTRAINT ck_recipe_rule_cooldown CHECK (cooldown_seconds >= 0),
    CONSTRAINT ck_recipe_rule_execution_mode
        CHECK (execution_mode IN ('SHADOW', 'ALERT', 'PROPOSE_COMMAND', 'AUTO_COMMAND')),
    CONSTRAINT ck_recipe_rule_condition_object CHECK (jsonb_typeof(condition_jsonb) = 'object'),
    CONSTRAINT ck_recipe_rule_action_object CHECK (jsonb_typeof(action_jsonb) = 'object'),
    CONSTRAINT ck_recipe_rule_max_delta
        CHECK (max_delta_per_command IS NULL OR (max_delta_per_command > 0)),
    CONSTRAINT ck_recipe_rule_max_hourly
        CHECK (max_auto_commands_per_hour IS NULL OR max_auto_commands_per_hour >= 1),
    CONSTRAINT ck_recipe_rule_max_batch
        CHECK (max_auto_commands_per_batch IS NULL OR max_auto_commands_per_batch >= 1),
    CONSTRAINT ck_recipe_rule_auto_limits
        CHECK (
            execution_mode <> 'AUTO_COMMAND'
            OR (
                max_delta_per_command IS NOT NULL
                AND max_auto_commands_per_hour IS NOT NULL
                AND max_auto_commands_per_batch IS NOT NULL
            )
        )
);

CREATE INDEX idx_recipe_rule_version_priority
    ON recipe_rule (recipe_version_id, priority ASC, rule_key ASC);

CREATE OR REPLACE FUNCTION recipe_rule_immutable_when_non_draft_guard()
RETURNS trigger
LANGUAGE plpgsql
AS $$
DECLARE
    parent_status VARCHAR(16);
    version_id UUID;
BEGIN
    IF TG_OP = 'DELETE' THEN
        version_id := OLD.recipe_version_id;
    ELSE
        version_id := NEW.recipe_version_id;
    END IF;
    SELECT rv.status INTO parent_status
    FROM recipe_version rv
    WHERE rv.id = version_id;
    IF NOT FOUND THEN
        IF TG_OP = 'DELETE' THEN
            RETURN OLD;
        END IF;
        RETURN NEW;
    END IF;
    IF parent_status <> 'DRAFT' THEN
        RAISE EXCEPTION 'recipe_rule mutations forbidden when parent recipe_version is %', parent_status
            USING ERRCODE = '55000';
    END IF;
    IF TG_OP = 'DELETE' THEN
        RETURN OLD;
    END IF;
    RETURN NEW;
END;
$$;

CREATE TRIGGER trg_recipe_rule_immutable_when_non_draft
    BEFORE INSERT OR UPDATE OR DELETE ON recipe_rule
    FOR EACH ROW
    EXECUTE FUNCTION recipe_rule_immutable_when_non_draft_guard();

ALTER TABLE command_audit_logs
    ADD COLUMN IF NOT EXISTS origin_type VARCHAR(32) NOT NULL DEFAULT 'OPERATOR',
    ADD COLUMN IF NOT EXISTS batch_run_id UUID,
    ADD COLUMN IF NOT EXISTS recipe_rule_id UUID,
    ADD COLUMN IF NOT EXISTS proposal_id UUID,
    ADD COLUMN IF NOT EXISTS ai_suggestion_id UUID;

ALTER TABLE command_audit_logs
    ADD CONSTRAINT ck_command_audit_origin_type
        CHECK (origin_type IN ('OPERATOR', 'RECIPE_PROPOSED', 'RECIPE_AUTO', 'AI_ASSISTED'));

CREATE TABLE recipe_command_proposal (
    id                  UUID         PRIMARY KEY,
    batch_run_id        UUID         NOT NULL,
    recipe_rule_id      UUID         NOT NULL,
    phase_id            UUID,
    site_id             VARCHAR(64)  NOT NULL,
    line_id             VARCHAR(64)  NOT NULL,
    tag_code            VARCHAR(128) NOT NULL,
    proposed_value      VARCHAR(255) NOT NULL,
    reason              TEXT         NOT NULL,
    trigger_vector_jsonb JSONB       NOT NULL DEFAULT '{}'::jsonb,
    status              VARCHAR(32)  NOT NULL DEFAULT 'PENDING',
    created_at          TIMESTAMPTZ  NOT NULL,
    expires_at          TIMESTAMPTZ  NOT NULL,
    command_id          UUID,
    reviewed_by         VARCHAR(255),
    reviewed_at         TIMESTAMPTZ,
    review_note         TEXT,
    CONSTRAINT fk_recipe_proposal_batch
        FOREIGN KEY (batch_run_id) REFERENCES batch_run (id) ON DELETE RESTRICT,
    CONSTRAINT fk_recipe_proposal_rule
        FOREIGN KEY (recipe_rule_id) REFERENCES recipe_rule (id) ON DELETE RESTRICT,
    CONSTRAINT fk_recipe_proposal_phase
        FOREIGN KEY (phase_id) REFERENCES recipe_phase (id) ON DELETE RESTRICT,
    CONSTRAINT fk_recipe_proposal_command
        FOREIGN KEY (command_id) REFERENCES command_audit_logs (command_id) ON DELETE RESTRICT,
    CONSTRAINT fk_recipe_proposal_reviewed_by
        FOREIGN KEY (reviewed_by) REFERENCES actors (actor_id),
    CONSTRAINT ck_recipe_proposal_status
        CHECK (status IN ('PENDING', 'ACCEPTED', 'MODIFIED_ACCEPTED', 'REJECTED', 'EXPIRED')),
    CONSTRAINT ck_recipe_proposal_expires_after_created
        CHECK (expires_at > created_at),
    CONSTRAINT ck_recipe_proposal_trigger_object
        CHECK (jsonb_typeof(trigger_vector_jsonb) = 'object'),
    CONSTRAINT ck_recipe_proposal_accepted_consistency
        CHECK (
            status NOT IN ('ACCEPTED', 'MODIFIED_ACCEPTED')
            OR (
                command_id IS NOT NULL
                AND reviewed_by IS NOT NULL
                AND reviewed_at IS NOT NULL
            )
        ),
    CONSTRAINT ck_recipe_proposal_non_accepted_command
        CHECK (
            status NOT IN ('PENDING', 'REJECTED', 'EXPIRED')
            OR command_id IS NULL
        ),
    CONSTRAINT ck_recipe_proposal_rejected_consistency
        CHECK (
            status <> 'REJECTED'
            OR (reviewed_by IS NOT NULL AND reviewed_at IS NOT NULL)
        )
);

CREATE UNIQUE INDEX uq_recipe_proposal_pending_per_rule
    ON recipe_command_proposal (batch_run_id, recipe_rule_id)
    WHERE status = 'PENDING';

CREATE INDEX idx_recipe_proposal_batch_status_created
    ON recipe_command_proposal (batch_run_id, status, created_at DESC, id DESC);

CREATE INDEX idx_recipe_proposal_pending_expiry
    ON recipe_command_proposal (expires_at ASC)
    WHERE status = 'PENDING';

CREATE TABLE recipe_rule_execution_log (
    id                  UUID         PRIMARY KEY,
    batch_run_id        UUID         NOT NULL,
    recipe_rule_id      UUID         NOT NULL,
    phase_id            UUID,
    triggered_at        TIMESTAMPTZ  NOT NULL,
    input_vector_jsonb  JSONB        NOT NULL DEFAULT '{}'::jsonb,
    execution_mode      VARCHAR(32)  NOT NULL,
    outcome             VARCHAR(48)  NOT NULL,
    detail              TEXT,
    command_id          UUID,
    proposal_id         UUID,
    CONSTRAINT fk_recipe_exec_log_batch
        FOREIGN KEY (batch_run_id) REFERENCES batch_run (id) ON DELETE RESTRICT,
    CONSTRAINT fk_recipe_exec_log_rule
        FOREIGN KEY (recipe_rule_id) REFERENCES recipe_rule (id) ON DELETE RESTRICT,
    CONSTRAINT fk_recipe_exec_log_phase
        FOREIGN KEY (phase_id) REFERENCES recipe_phase (id) ON DELETE RESTRICT,
    CONSTRAINT fk_recipe_exec_log_command
        FOREIGN KEY (command_id) REFERENCES command_audit_logs (command_id) ON DELETE RESTRICT,
    CONSTRAINT fk_recipe_exec_log_proposal
        FOREIGN KEY (proposal_id) REFERENCES recipe_command_proposal (id) ON DELETE RESTRICT,
    CONSTRAINT ck_recipe_exec_log_execution_mode
        CHECK (execution_mode IN ('SHADOW', 'ALERT', 'PROPOSE_COMMAND', 'AUTO_COMMAND')),
    CONSTRAINT ck_recipe_exec_log_outcome
        CHECK (outcome IN (
            'SHADOW_MATCHED', 'ALERT_EMITTED', 'PROPOSAL_CREATED', 'PROPOSAL_DEDUPLICATED',
            'DOWNGRADED_TO_PROPOSAL', 'SKIPPED_IN_FLIGHT', 'BLOCKED_STEP_LIMIT', 'BLOCKED_RATE_CAP',
            'BLOCKED_CIRCUIT_OPEN', 'BLOCKED_SIGNAL_INVALID', 'AUTO_DISPATCHED', 'AUTO_REJECTED_COMMAND'
        )),
    CONSTRAINT ck_recipe_exec_log_input_object
        CHECK (jsonb_typeof(input_vector_jsonb) = 'object')
);

CREATE INDEX idx_recipe_rule_exec_batch_time
    ON recipe_rule_execution_log (batch_run_id, triggered_at DESC, id DESC);

CREATE INDEX idx_recipe_rule_exec_batch_rule_time
    ON recipe_rule_execution_log (batch_run_id, recipe_rule_id, triggered_at DESC);

CREATE OR REPLACE FUNCTION recipe_rule_execution_log_append_only_guard()
RETURNS trigger
LANGUAGE plpgsql
AS $$
BEGIN
    RAISE EXCEPTION 'recipe_rule_execution_log is append-only; % is forbidden', TG_OP
        USING ERRCODE = '55000';
END;
$$;

CREATE TRIGGER trg_recipe_rule_execution_log_append_only
    BEFORE UPDATE OR DELETE ON recipe_rule_execution_log
    FOR EACH ROW
    EXECUTE FUNCTION recipe_rule_execution_log_append_only_guard();

CREATE INDEX idx_command_audit_in_flight
    ON command_audit_logs (site_id, line_id, tag_code)
    WHERE status = 'VALIDATED_DISPATCHED';

CREATE INDEX idx_command_audit_recipe_auto
    ON command_audit_logs (batch_run_id, recipe_rule_id, created_at DESC)
    WHERE origin_type = 'RECIPE_AUTO';

CREATE INDEX idx_command_audit_batch_created
    ON command_audit_logs (batch_run_id, created_at DESC)
    WHERE batch_run_id IS NOT NULL;

CREATE OR REPLACE FUNCTION command_audit_logs_immutable_guard()
RETURNS trigger
LANGUAGE plpgsql
AS $$
BEGIN
    IF TG_OP = 'DELETE' THEN
        RAISE EXCEPTION 'command_audit_logs is append-only; DELETE is forbidden';
    END IF;

    IF NEW.command_id IS DISTINCT FROM OLD.command_id
        OR NEW.site_id IS DISTINCT FROM OLD.site_id
        OR NEW.line_id IS DISTINCT FROM OLD.line_id
        OR NEW.tag_code IS DISTINCT FROM OLD.tag_code
        OR NEW.requested_value IS DISTINCT FROM OLD.requested_value
        OR NEW.previous_value IS DISTINCT FROM OLD.previous_value
        OR NEW.requested_by IS DISTINCT FROM OLD.requested_by
        OR NEW.reason IS DISTINCT FROM OLD.reason
        OR NEW.created_at IS DISTINCT FROM OLD.created_at
        OR NEW.origin_type IS DISTINCT FROM OLD.origin_type
        OR NEW.batch_run_id IS DISTINCT FROM OLD.batch_run_id
        OR NEW.recipe_rule_id IS DISTINCT FROM OLD.recipe_rule_id
        OR NEW.proposal_id IS DISTINCT FROM OLD.proposal_id
        OR NEW.ai_suggestion_id IS DISTINCT FROM OLD.ai_suggestion_id THEN
        RAISE EXCEPTION 'command_audit_logs identity columns are immutable';
    END IF;

    IF OLD.status = 'VALIDATED_DISPATCHED'
        AND NEW.status IN ('ACKED', 'FAILED_EDGE', 'TIMEOUT') THEN
        IF NEW.status = 'TIMEOUT' AND NEW.applied_value IS NOT NULL THEN
            RAISE EXCEPTION 'command_audit_logs TIMEOUT transition requires applied_value NULL';
        END IF;
        RETURN NEW;
    END IF;

    IF NEW.status IS DISTINCT FROM OLD.status
        OR NEW.rejection_reason IS DISTINCT FROM OLD.rejection_reason
        OR NEW.applied_value IS DISTINCT FROM OLD.applied_value
        OR NEW.acked_at IS DISTINCT FROM OLD.acked_at THEN
        RAISE EXCEPTION
            'command_audit_logs status may only transition from VALIDATED_DISPATCHED to ACKED, FAILED_EDGE, or TIMEOUT';
    END IF;

    RETURN NEW;
END;
$$;