-- M6.1: Process context, versioned recipes, batch run lifecycle

CREATE TABLE line_process_profile (
    site_id             VARCHAR(64)  NOT NULL,
    line_id             VARCHAR(64)  NOT NULL,
    process_type        VARCHAR(128) NOT NULL,
    unit_operations     TEXT,
    utilities_summary   TEXT,
    vessel_constraints  TEXT,
    safety_notes        TEXT,
    owner_actor_id      VARCHAR(255) NOT NULL,
    updated_at          TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT pk_line_process_profile PRIMARY KEY (site_id, line_id),
    CONSTRAINT fk_line_process_profile_line
        FOREIGN KEY (site_id, line_id) REFERENCES lines (site_id, id) ON DELETE CASCADE,
    CONSTRAINT fk_line_process_profile_owner
        FOREIGN KEY (owner_actor_id) REFERENCES actors (actor_id),
    CONSTRAINT ck_line_process_profile_process_type
        CHECK (length(btrim(process_type)) > 0),
    CONSTRAINT ck_line_process_profile_owner
        CHECK (length(btrim(owner_actor_id)) > 0)
);

CREATE TABLE tag_process_semantics (
    tag_id                  UUID         PRIMARY KEY,
    equipment_id            UUID,
    equipment_label         VARCHAR(128),
    signal_role             VARCHAR(32)  NOT NULL,
    control_effects_jsonb   JSONB        NOT NULL DEFAULT '[]'::jsonb,
    operating_notes         TEXT,
    owner_actor_id          VARCHAR(255) NOT NULL,
    updated_at              TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT fk_tag_semantics_tag
        FOREIGN KEY (tag_id) REFERENCES tag_mappings (id) ON DELETE CASCADE,
    CONSTRAINT fk_tag_semantics_equipment
        FOREIGN KEY (equipment_id) REFERENCES logbook_equipment (id) ON DELETE SET NULL,
    CONSTRAINT fk_tag_semantics_owner
        FOREIGN KEY (owner_actor_id) REFERENCES actors (actor_id),
    CONSTRAINT ck_tag_semantics_signal_role
        CHECK (signal_role IN ('PV', 'MV', 'SP', 'DISTURBANCE', 'UTILITY')),
    CONSTRAINT ck_tag_semantics_control_effects_array
        CHECK (jsonb_typeof(control_effects_jsonb) = 'array'),
    CONSTRAINT ck_tag_semantics_owner
        CHECK (length(btrim(owner_actor_id)) > 0)
);

CREATE INDEX idx_tag_semantics_equipment
    ON tag_process_semantics (equipment_id)
    WHERE equipment_id IS NOT NULL;

CREATE INDEX idx_tag_semantics_signal_role ON tag_process_semantics (signal_role);

CREATE TABLE recipe (
    id              UUID         PRIMARY KEY,
    site_id         VARCHAR(64)  NOT NULL,
    line_id         VARCHAR(64)  NOT NULL,
    code            VARCHAR(64)  NOT NULL,
    name            VARCHAR(255) NOT NULL,
    description     TEXT,
    owner_actor_id  VARCHAR(255) NOT NULL,
    created_at      TIMESTAMPTZ  NOT NULL,
    CONSTRAINT fk_recipe_line
        FOREIGN KEY (site_id, line_id) REFERENCES lines (site_id, id) ON DELETE CASCADE,
    CONSTRAINT fk_recipe_owner
        FOREIGN KEY (owner_actor_id) REFERENCES actors (actor_id),
    CONSTRAINT uq_recipe_site_line_code UNIQUE (site_id, line_id, code),
    CONSTRAINT ck_recipe_code_nonblank CHECK (length(btrim(code)) > 0),
    CONSTRAINT ck_recipe_name_nonblank CHECK (length(btrim(name)) > 0),
    CONSTRAINT ck_recipe_owner_nonblank CHECK (length(btrim(owner_actor_id)) > 0)
);

CREATE INDEX idx_recipe_site_line ON recipe (site_id, line_id);

CREATE TABLE recipe_version (
    id                  UUID         PRIMARY KEY,
    recipe_id           UUID         NOT NULL,
    version_number      INTEGER      NOT NULL,
    status              VARCHAR(16)  NOT NULL DEFAULT 'DRAFT',
    product_family      VARCHAR(128),
    cqa_jsonb           JSONB        NOT NULL DEFAULT '[]'::jsonb,
    failure_modes_jsonb JSONB        NOT NULL DEFAULT '[]'::jsonb,
    config_hash         VARCHAR(64),
    created_by          VARCHAR(255) NOT NULL,
    created_at          TIMESTAMPTZ  NOT NULL,
    approved_by         VARCHAR(255),
    approved_at         TIMESTAMPTZ,
    CONSTRAINT fk_recipe_version_recipe
        FOREIGN KEY (recipe_id) REFERENCES recipe (id) ON DELETE CASCADE,
    CONSTRAINT fk_recipe_version_created_by
        FOREIGN KEY (created_by) REFERENCES actors (actor_id),
    CONSTRAINT fk_recipe_version_approved_by
        FOREIGN KEY (approved_by) REFERENCES actors (actor_id),
    CONSTRAINT uq_recipe_version_recipe_num UNIQUE (recipe_id, version_number),
    CONSTRAINT ck_recipe_version_number_pos CHECK (version_number >= 1),
    CONSTRAINT ck_recipe_version_status
        CHECK (status IN ('DRAFT', 'APPROVED', 'ARCHIVED')),
    CONSTRAINT ck_recipe_version_jsonb_types
        CHECK (jsonb_typeof(cqa_jsonb) = 'array' AND jsonb_typeof(failure_modes_jsonb) = 'array'),
    CONSTRAINT ck_recipe_version_no_self_approval
        CHECK (approved_by IS NULL OR approved_by <> created_by),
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
            OR (status = 'ARCHIVED')
        )
);

CREATE INDEX idx_recipe_version_recipe_status
    ON recipe_version (recipe_id, status, version_number DESC);

CREATE OR REPLACE FUNCTION recipe_version_approved_immutable_guard()
RETURNS trigger
LANGUAGE plpgsql
AS $$
BEGIN
    IF TG_OP <> 'UPDATE' THEN
        RETURN NEW;
    END IF;
    IF OLD.status = 'ARCHIVED' THEN
        RAISE EXCEPTION 'recipe_version ARCHIVED rows are immutable'
            USING ERRCODE = '55000';
    END IF;
    IF OLD.status = 'APPROVED' THEN
        IF NEW.status = 'ARCHIVED'
            AND NEW.recipe_id IS NOT DISTINCT FROM OLD.recipe_id
            AND NEW.version_number IS NOT DISTINCT FROM OLD.version_number
            AND NEW.product_family IS NOT DISTINCT FROM OLD.product_family
            AND NEW.cqa_jsonb IS NOT DISTINCT FROM OLD.cqa_jsonb
            AND NEW.failure_modes_jsonb IS NOT DISTINCT FROM OLD.failure_modes_jsonb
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
    BEFORE UPDATE ON recipe_version
    FOR EACH ROW
    EXECUTE FUNCTION recipe_version_approved_immutable_guard();

CREATE TABLE recipe_phase (
    id                      UUID         PRIMARY KEY,
    recipe_version_id       UUID         NOT NULL,
    sequence_order          INTEGER      NOT NULL,
    phase_code              VARCHAR(64)  NOT NULL,
    name                    VARCHAR(255) NOT NULL,
    phase_objective         TEXT,
    entry_criteria          TEXT,
    exit_criteria           TEXT,
    target_duration_sec     INTEGER,
    max_duration_sec        INTEGER,
    target_setpoints_jsonb  JSONB        NOT NULL DEFAULT '[]'::jsonb,
    allowed_manipulated_tags TEXT[]      NOT NULL DEFAULT '{}'::text[],
    CONSTRAINT fk_recipe_phase_version
        FOREIGN KEY (recipe_version_id) REFERENCES recipe_version (id) ON DELETE CASCADE,
    CONSTRAINT uq_recipe_phase_version_order UNIQUE (recipe_version_id, sequence_order),
    CONSTRAINT uq_recipe_phase_version_code UNIQUE (recipe_version_id, phase_code),
    CONSTRAINT ck_recipe_phase_seq_pos CHECK (sequence_order >= 1),
    CONSTRAINT ck_recipe_phase_code_nonblank CHECK (length(btrim(phase_code)) > 0),
    CONSTRAINT ck_recipe_phase_name_nonblank CHECK (length(btrim(name)) > 0),
    CONSTRAINT ck_recipe_phase_target_duration
        CHECK (target_duration_sec IS NULL OR target_duration_sec > 0),
    CONSTRAINT ck_recipe_phase_max_duration
        CHECK (max_duration_sec IS NULL OR max_duration_sec > 0),
    CONSTRAINT ck_recipe_phase_duration_order
        CHECK (target_duration_sec IS NULL OR max_duration_sec IS NULL OR max_duration_sec >= target_duration_sec),
    CONSTRAINT ck_recipe_phase_setpoints_array
        CHECK (jsonb_typeof(target_setpoints_jsonb) = 'array')
);

CREATE INDEX idx_recipe_phase_version_seq ON recipe_phase (recipe_version_id, sequence_order);

CREATE OR REPLACE FUNCTION recipe_phase_immutable_when_non_draft_guard()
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
        RAISE EXCEPTION 'recipe_phase mutations forbidden when parent recipe_version is %', parent_status
            USING ERRCODE = '55000';
    END IF;
    IF TG_OP = 'DELETE' THEN
        RETURN OLD;
    END IF;
    RETURN NEW;
END;
$$;

CREATE TRIGGER trg_recipe_phase_immutable_when_non_draft
    BEFORE INSERT OR UPDATE OR DELETE ON recipe_phase
    FOR EACH ROW
    EXECUTE FUNCTION recipe_phase_immutable_when_non_draft_guard();

CREATE TABLE batch_run (
    id                  UUID         PRIMARY KEY,
    site_id             VARCHAR(64)  NOT NULL,
    line_id             VARCHAR(64)  NOT NULL,
    recipe_version_id   UUID         NOT NULL,
    batch_code          VARCHAR(128) NOT NULL,
    status              VARCHAR(16)  NOT NULL,
    current_phase_id    UUID,
    auto_command_enabled BOOLEAN     NOT NULL DEFAULT FALSE,
    batch_context_jsonb JSONB        NOT NULL DEFAULT '{}'::jsonb,
    started_by          VARCHAR(255),
    started_at          TIMESTAMPTZ,
    ended_at            TIMESTAMPTZ,
    outcome_grade       VARCHAR(64),
    notes               TEXT,
    created_by          VARCHAR(255) NOT NULL,
    created_at          TIMESTAMPTZ  NOT NULL,
    CONSTRAINT fk_batch_run_line
        FOREIGN KEY (site_id, line_id) REFERENCES lines (site_id, id) ON DELETE RESTRICT,
    CONSTRAINT fk_batch_run_recipe_version
        FOREIGN KEY (recipe_version_id) REFERENCES recipe_version (id) ON DELETE RESTRICT,
    CONSTRAINT fk_batch_run_current_phase
        FOREIGN KEY (current_phase_id) REFERENCES recipe_phase (id) ON DELETE RESTRICT,
    CONSTRAINT fk_batch_run_created_by
        FOREIGN KEY (created_by) REFERENCES actors (actor_id),
    CONSTRAINT fk_batch_run_started_by
        FOREIGN KEY (started_by) REFERENCES actors (actor_id),
    CONSTRAINT uq_batch_run_site_line_code UNIQUE (site_id, line_id, batch_code),
    CONSTRAINT ck_batch_run_status
        CHECK (status IN ('PLANNED', 'RUNNING', 'PAUSED', 'COMPLETED', 'ABORTED')),
    CONSTRAINT ck_batch_run_code_nonblank CHECK (length(btrim(batch_code)) > 0),
    CONSTRAINT ck_batch_run_context_object CHECK (jsonb_typeof(batch_context_jsonb) = 'object'),
    CONSTRAINT ck_batch_run_running_has_start
        CHECK (
            status = 'PLANNED'
            OR (status = 'ABORTED' AND started_at IS NULL)
            OR (started_by IS NOT NULL AND started_at IS NOT NULL)
        ),
    CONSTRAINT ck_batch_run_running_has_phase
        CHECK (status NOT IN ('RUNNING', 'PAUSED') OR current_phase_id IS NOT NULL),
    CONSTRAINT ck_batch_run_ended_consistency
        CHECK (
            (status IN ('COMPLETED', 'ABORTED') AND ended_at IS NOT NULL)
            OR (status IN ('PLANNED', 'RUNNING', 'PAUSED') AND ended_at IS NULL)
        )
);

CREATE UNIQUE INDEX uq_batch_run_active_per_line
    ON batch_run (site_id, line_id)
    WHERE status IN ('RUNNING', 'PAUSED');

CREATE INDEX idx_batch_run_site_line_created
    ON batch_run (site_id, line_id, created_at DESC, id DESC);

CREATE INDEX idx_batch_run_recipe_version ON batch_run (recipe_version_id);

CREATE TABLE batch_phase_history (
    id                  UUID         PRIMARY KEY,
    batch_run_id        UUID         NOT NULL,
    from_phase_id       UUID,
    to_phase_id         UUID         NOT NULL,
    transition_source   VARCHAR(16)  NOT NULL,
    actor_or_rule_id    VARCHAR(255) NOT NULL,
    transitioned_at     TIMESTAMPTZ  NOT NULL,
    CONSTRAINT fk_batch_phase_hist_batch
        FOREIGN KEY (batch_run_id) REFERENCES batch_run (id) ON DELETE RESTRICT,
    CONSTRAINT fk_batch_phase_hist_from
        FOREIGN KEY (from_phase_id) REFERENCES recipe_phase (id) ON DELETE RESTRICT,
    CONSTRAINT fk_batch_phase_hist_to
        FOREIGN KEY (to_phase_id) REFERENCES recipe_phase (id) ON DELETE RESTRICT,
    CONSTRAINT ck_batch_phase_hist_source
        CHECK (transition_source IN ('MANUAL', 'RULE')),
    CONSTRAINT ck_batch_phase_hist_actor
        CHECK (length(btrim(actor_or_rule_id)) > 0),
    CONSTRAINT ck_batch_phase_hist_distinct_phases
        CHECK (from_phase_id IS NULL OR from_phase_id <> to_phase_id)
);

CREATE INDEX idx_batch_phase_hist_batch_time
    ON batch_phase_history (batch_run_id, transitioned_at ASC, id ASC);

CREATE OR REPLACE FUNCTION batch_phase_history_append_only_guard()
RETURNS trigger
LANGUAGE plpgsql
AS $$
BEGIN
    RAISE EXCEPTION 'batch_phase_history is append-only; % is forbidden', TG_OP
        USING ERRCODE = '55000';
END;
$$;

CREATE TRIGGER trg_batch_phase_history_append_only
    BEFORE UPDATE OR DELETE ON batch_phase_history
    FOR EACH ROW
    EXECUTE FUNCTION batch_phase_history_append_only_guard();