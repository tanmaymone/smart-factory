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
        OR NEW.created_at IS DISTINCT FROM OLD.created_at THEN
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