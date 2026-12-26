-- Drop manual round logbook; retain console biometrics, area reports, shift reports.

CREATE TABLE biometric_credential_audit (
    id                    UUID         PRIMARY KEY,
    target_actor_id       VARCHAR(255) NOT NULL,
    performed_by_actor_id VARCHAR(255) NOT NULL,
    action                VARCHAR(64)  NOT NULL,
    entity_id             VARCHAR(128) NOT NULL,
    summary               VARCHAR(512) NOT NULL,
    details_json          JSONB        NOT NULL DEFAULT '{}'::jsonb,
    occurred_at           TIMESTAMPTZ  NOT NULL,
    CONSTRAINT ck_biometric_credential_audit_summary
        CHECK (length(btrim(summary)) > 0)
);

CREATE INDEX idx_biometric_credential_audit_occurred
    ON biometric_credential_audit (occurred_at DESC, id DESC);

CREATE OR REPLACE FUNCTION biometric_credential_audit_append_only_guard()
RETURNS trigger
LANGUAGE plpgsql
AS $$
BEGIN
    RAISE EXCEPTION 'biometric_credential_audit is append-only; % is forbidden', TG_OP
        USING ERRCODE = '55000';
END;
$$;

CREATE TRIGGER trg_biometric_credential_audit_append_only
    BEFORE UPDATE OR DELETE ON biometric_credential_audit
    FOR EACH ROW
    EXECUTE FUNCTION biometric_credential_audit_append_only_guard();

INSERT INTO biometric_credential_audit (
    id, target_actor_id, performed_by_actor_id, action, entity_id, summary, details_json, occurred_at)
SELECT
    e.id,
    COALESCE(
        NULLIF(btrim(e.details_json::jsonb ->> 'targetActorId'), ''),
        NULLIF(btrim(e.details_json::jsonb ->> 'actorId'), ''),
        e.actor_id),
    e.actor_id,
    e.action,
    e.entity_id,
    e.summary,
    CASE
        WHEN e.details_json IS NULL OR btrim(e.details_json) = '' THEN '{}'::jsonb
        ELSE e.details_json::jsonb
    END,
    e.occurred_at
FROM logbook_audit_events e
WHERE e.kind = 'field_credential';

DROP TRIGGER IF EXISTS trg_logbook_reading_immutable ON logbook_reading;
DROP TRIGGER IF EXISTS trg_logbook_reading_correction_append_only ON logbook_reading_correction;
DROP TRIGGER IF EXISTS trg_logbook_audit_events_append_only ON logbook_audit_events;

DROP TABLE IF EXISTS logbook_evidence_review;
DROP TABLE IF EXISTS logbook_correction_request;
DROP TABLE IF EXISTS logbook_reading_correction;
DROP TABLE IF EXISTS logbook_reading;
DROP TABLE IF EXISTS logbook_parameter;
DROP TABLE IF EXISTS logbook_equipment;
DROP TABLE IF EXISTS logbook_operator_supervisor;
DROP TABLE IF EXISTS logbook_audit_events;

DROP FUNCTION IF EXISTS logbook_reading_immutable_guard();
DROP FUNCTION IF EXISTS logbook_reading_correction_append_only_guard();
DROP FUNCTION IF EXISTS logbook_audit_events_append_only_guard();

UPDATE logbook_credential_enrollment_tokens
   SET revoked_at = COALESCE(revoked_at, now())
 WHERE consumed_at IS NULL
   AND revoked_at IS NULL;

SELECT set_config('smartfactory.report_scope_delete', 'on', true);

DELETE FROM report_format_version
 WHERE format_id IN (
     SELECT id FROM report_format WHERE report_scope IN ('MANUAL_ONLY', 'COMBINED')
 );

DELETE FROM report_format
 WHERE report_scope IN ('MANUAL_ONLY', 'COMBINED');

ALTER TABLE report_format DROP CONSTRAINT IF EXISTS ck_report_format_scope;
ALTER TABLE report_format
    ADD CONSTRAINT ck_report_format_scope CHECK (report_scope = 'REGISTERED_ONLY');