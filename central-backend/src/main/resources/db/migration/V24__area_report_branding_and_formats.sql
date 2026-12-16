CREATE TABLE site_branding (
    site_id             VARCHAR(64)  PRIMARY KEY REFERENCES sites (id) ON DELETE RESTRICT,
    plant_display_name  VARCHAR(255) NULL,
    logo_object_key     VARCHAR(512) NULL,
    logo_content_type   VARCHAR(64)  NULL,
    logo_byte_size      INTEGER      NULL,
    updated_by          VARCHAR(255) NULL,
    updated_at          TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT ck_site_branding_plant_name
        CHECK (plant_display_name IS NULL OR length(btrim(plant_display_name)) BETWEEN 1 AND 255),
    CONSTRAINT ck_site_branding_logo_pair
        CHECK (
            (logo_object_key IS NULL AND logo_content_type IS NULL AND logo_byte_size IS NULL)
            OR (
                logo_object_key IS NOT NULL
                AND logo_content_type IS NOT NULL
                AND logo_byte_size IS NOT NULL
                AND logo_byte_size BETWEEN 1 AND 2097152
                AND logo_content_type IN ('image/png', 'image/jpeg')
            )
        )
);

CREATE TABLE report_format (
    id           UUID         PRIMARY KEY,
    site_id      VARCHAR(64)  NOT NULL,
    line_id      VARCHAR(64)  NOT NULL,
    area_id      UUID         NOT NULL REFERENCES logbook_area (id) ON DELETE RESTRICT,
    report_scope VARCHAR(32)  NOT NULL,
    created_at   TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at   TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT fk_report_format_line
        FOREIGN KEY (site_id, line_id) REFERENCES lines (site_id, id) ON DELETE RESTRICT,
    CONSTRAINT ck_report_format_scope
        CHECK (report_scope IN ('MANUAL_ONLY', 'REGISTERED_ONLY', 'COMBINED')),
    CONSTRAINT uq_report_format_scope
        UNIQUE (site_id, line_id, area_id, report_scope)
);

CREATE INDEX idx_report_format_site_line ON report_format (site_id, line_id);

CREATE TABLE report_format_version (
    id                  UUID         PRIMARY KEY,
    format_id           UUID         NOT NULL REFERENCES report_format (id) ON DELETE RESTRICT,
    version_number      INTEGER      NOT NULL CHECK (version_number >= 1),
    status              VARCHAR(16)  NOT NULL DEFAULT 'DRAFT',
    draft_revision      INTEGER      NOT NULL DEFAULT 1 CHECK (draft_revision >= 1),
    rev_no              INTEGER      NULL CHECK (rev_no IS NULL OR rev_no >= 1),
    doc_no              VARCHAR(64)  NULL,
    effective_date      DATE         NULL,
    caption_template    VARCHAR(160) NOT NULL DEFAULT '{areaName} — {reportScopeLabel}',
    format_config_jsonb JSONB        NOT NULL DEFAULT '{}',
    config_hash         CHAR(64)     NULL,
    created_by          VARCHAR(255) NOT NULL,
    created_at          TIMESTAMPTZ  NOT NULL DEFAULT now(),
    published_by        VARCHAR(255) NULL,
    published_at        TIMESTAMPTZ  NULL,
    CONSTRAINT ck_report_version_status
        CHECK (status IN ('DRAFT', 'PUBLISHED', 'ARCHIVED')),
    CONSTRAINT ck_report_version_config_json
        CHECK (jsonb_typeof(format_config_jsonb) = 'object'),
    CONSTRAINT uq_report_version_number
        UNIQUE (format_id, version_number),
    CONSTRAINT uq_report_version_rev_no
        UNIQUE (format_id, rev_no),
    CONSTRAINT ck_report_version_publish_shape
        CHECK (
            (status = 'DRAFT'
                AND rev_no IS NULL
                AND config_hash IS NULL
                AND published_by IS NULL
                AND published_at IS NULL
                AND (doc_no IS NULL OR length(btrim(doc_no)) BETWEEN 1 AND 64))
            OR (status IN ('PUBLISHED', 'ARCHIVED')
                AND rev_no IS NOT NULL AND rev_no >= 1
                AND doc_no IS NOT NULL AND length(btrim(doc_no)) BETWEEN 1 AND 64
                AND effective_date IS NOT NULL
                AND config_hash IS NOT NULL AND char_length(config_hash) = 64
                AND published_by IS NOT NULL
                AND published_at IS NOT NULL)
        )
);

CREATE UNIQUE INDEX uq_report_version_one_draft
    ON report_format_version (format_id)
    WHERE status = 'DRAFT';

CREATE UNIQUE INDEX uq_report_version_one_published
    ON report_format_version (format_id)
    WHERE status = 'PUBLISHED';

CREATE INDEX idx_report_version_format_status
    ON report_format_version (format_id, status, version_number DESC);

CREATE OR REPLACE FUNCTION report_format_version_published_immutable_guard()
RETURNS trigger
LANGUAGE plpgsql
AS $$
BEGIN
    IF TG_OP = 'DELETE' THEN
        IF coalesce(current_setting('smartfactory.report_scope_delete', true), '') = 'on' THEN
            RETURN OLD;
        END IF;
        IF OLD.status IN ('PUBLISHED', 'ARCHIVED') THEN
            RAISE EXCEPTION 'report_format_version published/archived rows cannot be deleted'
                USING ERRCODE = '55000';
        END IF;
        RETURN OLD;
    END IF;

    IF TG_OP <> 'UPDATE' THEN
        RETURN NEW;
    END IF;

    IF OLD.status = 'ARCHIVED' THEN
        RAISE EXCEPTION 'report_format_version ARCHIVED rows are immutable'
            USING ERRCODE = '55000';
    END IF;

    IF OLD.status = 'PUBLISHED' THEN
        IF NEW.status = 'ARCHIVED'
            AND NEW.id IS NOT DISTINCT FROM OLD.id
            AND NEW.format_id IS NOT DISTINCT FROM OLD.format_id
            AND NEW.version_number IS NOT DISTINCT FROM OLD.version_number
            AND NEW.draft_revision IS NOT DISTINCT FROM OLD.draft_revision
            AND NEW.rev_no IS NOT DISTINCT FROM OLD.rev_no
            AND NEW.doc_no IS NOT DISTINCT FROM OLD.doc_no
            AND NEW.effective_date IS NOT DISTINCT FROM OLD.effective_date
            AND NEW.caption_template IS NOT DISTINCT FROM OLD.caption_template
            AND NEW.format_config_jsonb IS NOT DISTINCT FROM OLD.format_config_jsonb
            AND NEW.config_hash IS NOT DISTINCT FROM OLD.config_hash
            AND NEW.created_by IS NOT DISTINCT FROM OLD.created_by
            AND NEW.created_at IS NOT DISTINCT FROM OLD.created_at
            AND NEW.published_by IS NOT DISTINCT FROM OLD.published_by
            AND NEW.published_at IS NOT DISTINCT FROM OLD.published_at THEN
            RETURN NEW;
        END IF;
        RAISE EXCEPTION 'report_format_version PUBLISHED rows are immutable except ARCHIVED transition'
            USING ERRCODE = '55000';
    END IF;

    RETURN NEW;
END;
$$;

CREATE TRIGGER trg_report_format_version_published_immutable
    BEFORE UPDATE OR DELETE ON report_format_version
    FOR EACH ROW
    EXECUTE FUNCTION report_format_version_published_immutable_guard();