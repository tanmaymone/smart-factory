CREATE TABLE hmi_screen (
    id              UUID         PRIMARY KEY,
    site_id         VARCHAR(64)  NOT NULL,
    line_id         VARCHAR(64)  NOT NULL,
    screen_code     VARCHAR(64)  NOT NULL,
    name            VARCHAR(255) NOT NULL,
    is_default      BOOLEAN      NOT NULL DEFAULT FALSE,
    owner_actor_id  VARCHAR(255) NOT NULL,
    created_at      TIMESTAMPTZ  NOT NULL,
    updated_at      TIMESTAMPTZ  NOT NULL,
    CONSTRAINT fk_hmi_screen_line
        FOREIGN KEY (site_id, line_id) REFERENCES lines (site_id, id) ON DELETE RESTRICT,
    CONSTRAINT fk_hmi_screen_owner
        FOREIGN KEY (owner_actor_id) REFERENCES actors (actor_id),
    CONSTRAINT uq_hmi_screen_code UNIQUE (site_id, line_id, screen_code),
    CONSTRAINT ck_hmi_screen_code
        CHECK (screen_code ~ '^[A-Za-z0-9_-]{1,64}$')
);

CREATE UNIQUE INDEX uq_hmi_screen_one_default
    ON hmi_screen (site_id, line_id)
    WHERE is_default;

CREATE INDEX idx_hmi_screen_site_line ON hmi_screen (site_id, line_id);

CREATE TABLE hmi_screen_version (
    id                       UUID         PRIMARY KEY,
    screen_id                UUID         NOT NULL,
    version_number           INTEGER      NOT NULL,
    status                   VARCHAR(16)  NOT NULL DEFAULT 'DRAFT',
    revision                 INTEGER      NOT NULL DEFAULT 1,
    canvas_width             INTEGER      NOT NULL,
    canvas_height            INTEGER      NOT NULL,
    background_object_key    VARCHAR(512),
    background_content_type  VARCHAR(64),
    elements_jsonb           JSONB        NOT NULL DEFAULT '[]'::jsonb,
    referenced_tag_codes     TEXT[]       NOT NULL DEFAULT '{}'::text[],
    config_hash              VARCHAR(64),
    owner_actor_id           VARCHAR(255) NOT NULL,
    created_by               VARCHAR(255) NOT NULL,
    created_at               TIMESTAMPTZ  NOT NULL,
    published_by             VARCHAR(255),
    published_at             TIMESTAMPTZ,
    CONSTRAINT fk_hmi_version_screen
        FOREIGN KEY (screen_id) REFERENCES hmi_screen (id) ON DELETE RESTRICT,
    CONSTRAINT fk_hmi_version_owner
        FOREIGN KEY (owner_actor_id) REFERENCES actors (actor_id),
    CONSTRAINT fk_hmi_version_created_by
        FOREIGN KEY (created_by) REFERENCES actors (actor_id),
    CONSTRAINT fk_hmi_version_published_by
        FOREIGN KEY (published_by) REFERENCES actors (actor_id),
    CONSTRAINT uq_hmi_version_screen_num UNIQUE (screen_id, version_number),
    CONSTRAINT ck_hmi_version_number_pos CHECK (version_number >= 1),
    CONSTRAINT ck_hmi_version_revision_pos CHECK (revision >= 1),
    CONSTRAINT ck_hmi_version_status
        CHECK (status IN ('DRAFT', 'PUBLISHED', 'ARCHIVED')),
    CONSTRAINT ck_hmi_version_canvas_width CHECK (canvas_width BETWEEN 64 AND 4096),
    CONSTRAINT ck_hmi_version_canvas_height CHECK (canvas_height BETWEEN 64 AND 4096),
    CONSTRAINT ck_hmi_version_elements_array
        CHECK (jsonb_typeof(elements_jsonb) = 'array'),
    CONSTRAINT ck_hmi_version_background_pair
        CHECK ((background_object_key IS NULL) = (background_content_type IS NULL)),
    CONSTRAINT ck_hmi_version_publish_consistency
        CHECK (
            (status = 'DRAFT'
                AND published_by IS NULL
                AND published_at IS NULL
                AND config_hash IS NULL)
            OR (status IN ('PUBLISHED', 'ARCHIVED')
                AND published_by IS NOT NULL
                AND published_at IS NOT NULL
                AND config_hash IS NOT NULL
                AND length(config_hash) = 64)
        )
);

CREATE UNIQUE INDEX uq_hmi_version_one_published
    ON hmi_screen_version (screen_id)
    WHERE status = 'PUBLISHED';

CREATE UNIQUE INDEX uq_hmi_version_one_draft
    ON hmi_screen_version (screen_id)
    WHERE status = 'DRAFT';

CREATE INDEX idx_hmi_version_screen_status
    ON hmi_screen_version (screen_id, status, version_number DESC);

CREATE OR REPLACE FUNCTION hmi_screen_version_published_immutable_guard()
RETURNS trigger
LANGUAGE plpgsql
AS $$
BEGIN
    IF TG_OP = 'DELETE' THEN
        IF coalesce(current_setting('smartfactory.hmi_scope_delete', true), '') = 'on' THEN
            RETURN OLD;
        END IF;
        IF OLD.status IN ('PUBLISHED', 'ARCHIVED') THEN
            RAISE EXCEPTION 'hmi_screen_version published/archived rows cannot be deleted'
                USING ERRCODE = '55000';
        END IF;
        RETURN OLD;
    END IF;

    IF TG_OP <> 'UPDATE' THEN
        RETURN NEW;
    END IF;

    IF OLD.status = 'ARCHIVED' THEN
        RAISE EXCEPTION 'hmi_screen_version ARCHIVED rows are immutable'
            USING ERRCODE = '55000';
    END IF;

    IF OLD.status = 'PUBLISHED' THEN
        IF NEW.status = 'ARCHIVED'
            AND NEW.id IS NOT DISTINCT FROM OLD.id
            AND NEW.screen_id IS NOT DISTINCT FROM OLD.screen_id
            AND NEW.version_number IS NOT DISTINCT FROM OLD.version_number
            AND NEW.revision IS NOT DISTINCT FROM OLD.revision
            AND NEW.canvas_width IS NOT DISTINCT FROM OLD.canvas_width
            AND NEW.canvas_height IS NOT DISTINCT FROM OLD.canvas_height
            AND NEW.background_object_key IS NOT DISTINCT FROM OLD.background_object_key
            AND NEW.background_content_type IS NOT DISTINCT FROM OLD.background_content_type
            AND NEW.elements_jsonb IS NOT DISTINCT FROM OLD.elements_jsonb
            AND NEW.referenced_tag_codes IS NOT DISTINCT FROM OLD.referenced_tag_codes
            AND NEW.config_hash IS NOT DISTINCT FROM OLD.config_hash
            AND NEW.owner_actor_id IS NOT DISTINCT FROM OLD.owner_actor_id
            AND NEW.created_by IS NOT DISTINCT FROM OLD.created_by
            AND NEW.created_at IS NOT DISTINCT FROM OLD.created_at
            AND NEW.published_by IS NOT DISTINCT FROM OLD.published_by
            AND NEW.published_at IS NOT DISTINCT FROM OLD.published_at THEN
            RETURN NEW;
        END IF;
        RAISE EXCEPTION 'hmi_screen_version PUBLISHED rows are immutable except ARCHIVED transition'
            USING ERRCODE = '55000';
    END IF;

    RETURN NEW;
END;
$$;

CREATE TRIGGER trg_hmi_screen_version_published_immutable
    BEFORE UPDATE OR DELETE ON hmi_screen_version
    FOR EACH ROW
    EXECUTE FUNCTION hmi_screen_version_published_immutable_guard();