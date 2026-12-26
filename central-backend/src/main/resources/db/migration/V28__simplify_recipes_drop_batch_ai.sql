-- M6 simplification: drop batch/AI/process-context legacy; recreate condition→action recipe model

ALTER TABLE command_audit_logs
    ADD COLUMN IF NOT EXISTS recipe_id UUID,
    ADD COLUMN IF NOT EXISTS recipe_version_id UUID;

CREATE OR REPLACE FUNCTION command_audit_logs_immutable_guard()
RETURNS trigger
LANGUAGE plpgsql
AS $$
BEGIN
    IF TG_OP = 'DELETE' THEN
        RAISE EXCEPTION 'command_audit_logs is append-only; DELETE is forbidden'
            USING ERRCODE = 'P0001';
    END IF;

    IF NEW.command_id IS DISTINCT FROM OLD.command_id
        OR NEW.site_id IS DISTINCT FROM OLD.site_id
        OR NEW.line_id IS DISTINCT FROM OLD.line_id
        OR NEW.tag_code IS DISTINCT FROM OLD.tag_code
        OR NEW.requested_value IS DISTINCT FROM OLD.requested_value
        OR NEW.previous_value IS DISTINCT FROM OLD.previous_value
        OR NEW.requested_by IS DISTINCT FROM OLD.requested_by
        OR NEW.reason IS DISTINCT FROM OLD.reason
        OR NEW.created_at IS DISTINCT FROM OLD.created_at THEN
        RAISE EXCEPTION 'command_audit_logs identity columns are immutable'
            USING ERRCODE = 'P0001';
    END IF;

    IF NEW.origin_type IS DISTINCT FROM OLD.origin_type
        OR NEW.batch_run_id IS DISTINCT FROM OLD.batch_run_id
        OR NEW.recipe_rule_id IS DISTINCT FROM OLD.recipe_rule_id
        OR NEW.proposal_id IS DISTINCT FROM OLD.proposal_id
        OR NEW.ai_suggestion_id IS DISTINCT FROM OLD.ai_suggestion_id
        OR NEW.recipe_id IS DISTINCT FROM OLD.recipe_id
        OR NEW.recipe_version_id IS DISTINCT FROM OLD.recipe_version_id THEN
        RAISE EXCEPTION 'command_audit_logs provenance columns are immutable'
            USING ERRCODE = 'P0001';
    END IF;

    IF OLD.status = 'VALIDATED_DISPATCHED'
        AND NEW.status IN ('ACKED', 'FAILED_EDGE', 'TIMEOUT') THEN
        IF NEW.status = 'TIMEOUT' AND NEW.applied_value IS NOT NULL THEN
            RAISE EXCEPTION 'command_audit_logs TIMEOUT transition requires applied_value NULL'
                USING ERRCODE = 'P0001';
        END IF;
        RETURN NEW;
    END IF;

    IF NEW.status IS DISTINCT FROM OLD.status
        OR NEW.rejection_reason IS DISTINCT FROM OLD.rejection_reason
        OR NEW.applied_value IS DISTINCT FROM OLD.applied_value
        OR NEW.acked_at IS DISTINCT FROM OLD.acked_at THEN
        RAISE EXCEPTION
            'command_audit_logs status may only transition from VALIDATED_DISPATCHED to ACKED, FAILED_EDGE, or TIMEOUT'
            USING ERRCODE = 'P0001';
    END IF;

    RETURN NEW;
END;
$$;

CREATE INDEX IF NOT EXISTS idx_command_audit_recipe_auto
    ON command_audit_logs (recipe_version_id, created_at DESC)
    WHERE origin_type = 'RECIPE_AUTO';

DROP TRIGGER IF EXISTS trg_recipe_rule_execution_log_append_only ON recipe_rule_execution_log;
DROP TRIGGER IF EXISTS trg_recipe_phase_immutable_when_non_draft ON recipe_phase;
DROP TRIGGER IF EXISTS trg_recipe_rule_immutable_when_non_draft ON recipe_rule;
DROP TRIGGER IF EXISTS trg_batch_phase_history_append_only ON batch_phase_history;
DROP TRIGGER IF EXISTS trg_recipe_version_approved_immutable ON recipe_version;

DROP FUNCTION IF EXISTS recipe_rule_execution_log_append_only_guard();
DROP FUNCTION IF EXISTS recipe_phase_immutable_when_non_draft_guard();
DROP FUNCTION IF EXISTS recipe_rule_immutable_when_non_draft_guard();
DROP FUNCTION IF EXISTS batch_phase_history_append_only_guard();

DROP TABLE IF EXISTS ai_batch_suggestion CASCADE;
DROP TABLE IF EXISTS recipe_command_proposal CASCADE;
DROP TABLE IF EXISTS recipe_rule_execution_log CASCADE;
DROP TABLE IF EXISTS batch_signal_metrics CASCADE;
DROP TABLE IF EXISTS batch_phase_history CASCADE;
DROP TABLE IF EXISTS golden_batch_profile CASCADE;
DROP TABLE IF EXISTS batch_phase_summary CASCADE;
DROP TABLE IF EXISTS batch_run CASCADE;
DROP TABLE IF EXISTS recipe_rule CASCADE;
DROP TABLE IF EXISTS recipe_phase CASCADE;
DROP TABLE IF EXISTS line_automation_policy CASCADE;
DROP TABLE IF EXISTS tag_process_semantics CASCADE;
DROP TABLE IF EXISTS line_process_profile CASCADE;
DROP TABLE IF EXISTS recipe_version CASCADE;
DROP TABLE IF EXISTS recipe CASCADE;

CREATE TABLE recipe (
    id                          UUID         PRIMARY KEY,
    site_id                     VARCHAR(64)  NOT NULL,
    line_id                     VARCHAR(64)  NOT NULL,
    code                        VARCHAR(64)  NOT NULL,
    name                        VARCHAR(255) NOT NULL,
    description                 TEXT,
    owner_actor_id              VARCHAR(255) NOT NULL,
    created_at                  TIMESTAMPTZ  NOT NULL,
    live                        BOOLEAN      NOT NULL DEFAULT FALSE,
    live_version_id             UUID,
    live_epoch                  BIGINT       NOT NULL DEFAULT 0,
    live_changed_by             VARCHAR(255),
    live_changed_at             TIMESTAMPTZ,
    not_live_reason             TEXT,
    consecutive_auto_failures   INTEGER      NOT NULL DEFAULT 0,
    CONSTRAINT fk_recipe_line
        FOREIGN KEY (site_id, line_id) REFERENCES lines (site_id, id) ON DELETE CASCADE,
    CONSTRAINT fk_recipe_owner
        FOREIGN KEY (owner_actor_id) REFERENCES actors (actor_id),
    CONSTRAINT uq_recipe_site_line_code UNIQUE (site_id, line_id, code),
    CONSTRAINT ck_recipe_code_nonblank CHECK (length(btrim(code)) > 0),
    CONSTRAINT ck_recipe_name_nonblank CHECK (length(btrim(name)) > 0),
    CONSTRAINT ck_recipe_owner_nonblank CHECK (length(btrim(owner_actor_id)) > 0),
    CONSTRAINT ck_recipe_live_pointer CHECK (live = FALSE OR live_version_id IS NOT NULL)
);

CREATE INDEX idx_recipe_site_line ON recipe (site_id, line_id);
CREATE INDEX idx_recipe_site_line_live ON recipe (site_id, line_id) WHERE live = TRUE;

CREATE TABLE recipe_version (
    id                      UUID         PRIMARY KEY,
    recipe_id               UUID         NOT NULL,
    version_number          INTEGER      NOT NULL,
    status                  VARCHAR(16)  NOT NULL DEFAULT 'DRAFT',
    condition_jsonb         JSONB,
    action_jsonb            JSONB,
    dwell_seconds           INTEGER      NOT NULL DEFAULT 0,
    cooldown_seconds        INTEGER      NOT NULL DEFAULT 0,
    max_delta_per_command   DOUBLE PRECISION,
    config_hash             VARCHAR(64),
    created_by              VARCHAR(255) NOT NULL,
    created_at              TIMESTAMPTZ  NOT NULL,
    approved_by             VARCHAR(255),
    approved_at             TIMESTAMPTZ,
    CONSTRAINT fk_recipe_version_recipe
        FOREIGN KEY (recipe_id) REFERENCES recipe (id) ON DELETE CASCADE,
    CONSTRAINT fk_recipe_version_created_by
        FOREIGN KEY (created_by) REFERENCES actors (actor_id),
    CONSTRAINT fk_recipe_version_approved_by
        FOREIGN KEY (approved_by) REFERENCES actors (actor_id),
    CONSTRAINT uq_recipe_version_recipe_num UNIQUE (recipe_id, version_number),
    CONSTRAINT uq_recipe_version_recipe_id UNIQUE (recipe_id, id),
    CONSTRAINT ck_recipe_version_number_pos CHECK (version_number >= 1),
    CONSTRAINT ck_recipe_version_status
        CHECK (status IN ('DRAFT', 'APPROVED', 'ARCHIVED')),
    CONSTRAINT ck_recipe_version_no_self_approval
        CHECK (approved_by IS NULL OR approved_by <> created_by),
    CONSTRAINT ck_recipe_version_json_objects
        CHECK (
            (condition_jsonb IS NULL OR jsonb_typeof(condition_jsonb) = 'object')
            AND (action_jsonb IS NULL OR jsonb_typeof(action_jsonb) = 'object')),
    CONSTRAINT ck_recipe_version_approved_complete
        CHECK (
            status <> 'APPROVED'
            OR (
                condition_jsonb IS NOT NULL
                AND action_jsonb IS NOT NULL
                AND config_hash IS NOT NULL
                AND approved_by IS NOT NULL
                AND approved_at IS NOT NULL)),
    CONSTRAINT ck_recipe_version_dwell CHECK (dwell_seconds >= 0),
    CONSTRAINT ck_recipe_version_cooldown CHECK (cooldown_seconds >= 0),
    CONSTRAINT ck_recipe_version_max_delta
        CHECK (max_delta_per_command IS NULL OR max_delta_per_command > 0),
    CONSTRAINT ck_recipe_version_approval_consistency
        CHECK (
            (status = 'DRAFT'
                AND approved_by IS NULL
                AND approved_at IS NULL
                AND config_hash IS NULL)
            OR (status = 'APPROVED'
                AND approved_by IS NOT NULL
                AND approved_at IS NOT NULL
                AND config_hash IS NOT NULL
                AND length(config_hash) = 64)
            OR (status = 'ARCHIVED'))
);

CREATE UNIQUE INDEX uq_recipe_version_one_approved
    ON recipe_version (recipe_id)
    WHERE status = 'APPROVED';
CREATE UNIQUE INDEX uq_recipe_version_one_draft
    ON recipe_version (recipe_id)
    WHERE status = 'DRAFT';
CREATE INDEX idx_recipe_version_recipe_status
    ON recipe_version (recipe_id, status, version_number DESC);

ALTER TABLE recipe
    ADD CONSTRAINT fk_recipe_live_version
        FOREIGN KEY (id, live_version_id)
        REFERENCES recipe_version (recipe_id, id)
        DEFERRABLE INITIALLY DEFERRED;

CREATE OR REPLACE FUNCTION recipe_version_approved_immutable_guard()
RETURNS trigger
LANGUAGE plpgsql
AS $$
BEGIN
    IF TG_OP = 'DELETE' THEN
        IF OLD.status = 'DRAFT'
            OR current_setting('smartfactory.recipe_scope_delete', true) = 'on' THEN
            RETURN OLD;
        END IF;
        RAISE EXCEPTION 'recipe_version DELETE forbidden for non-DRAFT without scope delete GUC'
            USING ERRCODE = '55000';
    END IF;

    IF TG_OP <> 'UPDATE' THEN
        RETURN NEW;
    END IF;

    IF OLD.status = 'ARCHIVED' THEN
        RAISE EXCEPTION 'recipe_version ARCHIVED rows are immutable'
            USING ERRCODE = '55000';
    END IF;

    IF OLD.status = 'APPROVED' THEN
        IF NEW.status = 'ARCHIVED'
            AND NEW.id IS NOT DISTINCT FROM OLD.id
            AND NEW.recipe_id IS NOT DISTINCT FROM OLD.recipe_id
            AND NEW.version_number IS NOT DISTINCT FROM OLD.version_number
            AND NEW.condition_jsonb IS NOT DISTINCT FROM OLD.condition_jsonb
            AND NEW.action_jsonb IS NOT DISTINCT FROM OLD.action_jsonb
            AND NEW.dwell_seconds IS NOT DISTINCT FROM OLD.dwell_seconds
            AND NEW.cooldown_seconds IS NOT DISTINCT FROM OLD.cooldown_seconds
            AND NEW.max_delta_per_command IS NOT DISTINCT FROM OLD.max_delta_per_command
            AND NEW.config_hash IS NOT DISTINCT FROM OLD.config_hash
            AND NEW.created_by IS NOT DISTINCT FROM OLD.created_by
            AND NEW.created_at IS NOT DISTINCT FROM OLD.created_at
            AND NEW.approved_by IS NOT DISTINCT FROM OLD.approved_by
            AND NEW.approved_at IS NOT DISTINCT FROM OLD.approved_at THEN
            RETURN NEW;
        END IF;
        RAISE EXCEPTION 'recipe_version APPROVED rows are immutable except ARCHIVED transition'
            USING ERRCODE = '55000';
    END IF;

    RETURN NEW;
END;
$$;

CREATE TRIGGER trg_recipe_version_approved_immutable
    BEFORE UPDATE OR DELETE ON recipe_version
    FOR EACH ROW
    EXECUTE FUNCTION recipe_version_approved_immutable_guard();

CREATE TABLE recipe_execution_log (
    id                  UUID         PRIMARY KEY,
    recipe_id           UUID         NOT NULL,
    recipe_version_id   UUID         NOT NULL,
    live_epoch          BIGINT       NOT NULL,
    site_id             VARCHAR(64)  NOT NULL,
    line_id             VARCHAR(64)  NOT NULL,
    triggered_at        TIMESTAMPTZ  NOT NULL,
    input_vector_jsonb  JSONB        NOT NULL DEFAULT '{}'::jsonb,
    outcome             VARCHAR(64)  NOT NULL,
    detail              TEXT,
    command_id          UUID,
    CONSTRAINT fk_recipe_exec_recipe
        FOREIGN KEY (recipe_id) REFERENCES recipe (id) ON DELETE CASCADE,
    CONSTRAINT fk_recipe_exec_version
        FOREIGN KEY (recipe_version_id) REFERENCES recipe_version (id) ON DELETE CASCADE,
    CONSTRAINT fk_recipe_exec_command
        FOREIGN KEY (command_id) REFERENCES command_audit_logs (command_id) ON DELETE RESTRICT,
    CONSTRAINT ck_recipe_exec_outcome CHECK (outcome IN (
        'MATCHED_DWELL_WAIT', 'SKIPPED_IN_FLIGHT', 'SKIPPED_COOLDOWN',
        'BLOCKED_SIGNAL_INVALID', 'BLOCKED_EDGE_OFFLINE', 'BLOCKED_STEP_LIMIT',
        'BLOCKED_CRITICAL_TAG', 'AUTO_DISPATCHED', 'AUTO_REJECTED_COMMAND', 'CIRCUIT_TRIPPED')),
    CONSTRAINT ck_recipe_exec_site_nonblank CHECK (length(btrim(site_id)) > 0),
    CONSTRAINT ck_recipe_exec_line_nonblank CHECK (length(btrim(line_id)) > 0),
    CONSTRAINT ck_recipe_exec_input_object CHECK (jsonb_typeof(input_vector_jsonb) = 'object')
);

CREATE UNIQUE INDEX uq_recipe_execution_log_command_id
    ON recipe_execution_log (command_id)
    WHERE command_id IS NOT NULL;
CREATE INDEX idx_recipe_exec_recipe_time
    ON recipe_execution_log (recipe_id, triggered_at DESC, id DESC);
CREATE INDEX idx_recipe_exec_site_line_time
    ON recipe_execution_log (site_id, line_id, triggered_at DESC, id DESC);

CREATE OR REPLACE FUNCTION recipe_execution_log_append_only_guard()
RETURNS trigger
LANGUAGE plpgsql
AS $$
BEGIN
    IF TG_OP = 'UPDATE' THEN
        RAISE EXCEPTION 'recipe_execution_log is append-only; UPDATE is forbidden'
            USING ERRCODE = '55000';
    END IF;
    IF TG_OP = 'DELETE' THEN
        IF current_setting('smartfactory.recipe_scope_delete', true) = 'on' THEN
            RETURN OLD;
        END IF;
        RAISE EXCEPTION 'recipe_execution_log DELETE forbidden without scope delete GUC'
            USING ERRCODE = '55000';
    END IF;
    RETURN NEW;
END;
$$;

CREATE TRIGGER trg_recipe_execution_log_append_only
    BEFORE UPDATE OR DELETE ON recipe_execution_log
    FOR EACH ROW
    EXECUTE FUNCTION recipe_execution_log_append_only_guard();