-- Allow DELETE of ARCHIVED rows; PUBLISHED still requires smartfactory.hmi_scope_delete.

CREATE OR REPLACE FUNCTION hmi_screen_version_published_immutable_guard()
RETURNS trigger
LANGUAGE plpgsql
AS $$
BEGIN
    IF TG_OP = 'DELETE' THEN
        IF coalesce(current_setting('smartfactory.hmi_scope_delete', true), '') = 'on' THEN
            RETURN OLD;
        END IF;
        IF OLD.status = 'PUBLISHED' THEN
            RAISE EXCEPTION 'hmi_screen_version published rows cannot be deleted'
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