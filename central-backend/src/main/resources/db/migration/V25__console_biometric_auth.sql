ALTER TABLE actors
    ADD COLUMN IF NOT EXISTS bootstrap BOOLEAN NOT NULL DEFAULT FALSE;

ALTER TABLE auth_sessions
    ADD COLUMN IF NOT EXISTS login_method VARCHAR(16) NOT NULL DEFAULT 'PASSWORD';

ALTER TABLE auth_sessions
    DROP CONSTRAINT IF EXISTS ck_auth_sessions_login_method;

ALTER TABLE auth_sessions
    ADD CONSTRAINT ck_auth_sessions_login_method
        CHECK (login_method IN ('PASSWORD', 'WEBAUTHN', 'FACE'));

ALTER TABLE logbook_credential_enrollment_tokens
    ADD COLUMN IF NOT EXISTS purpose VARCHAR(16) NOT NULL DEFAULT 'WEBAUTHN';

ALTER TABLE logbook_credential_enrollment_tokens
    DROP CONSTRAINT IF EXISTS ck_logbook_enrollment_token_purpose;

ALTER TABLE logbook_credential_enrollment_tokens
    ADD CONSTRAINT ck_logbook_enrollment_token_purpose
        CHECK (purpose IN ('WEBAUTHN', 'FACE'));

ALTER TABLE logbook_credential_enrollment_tokens
    ADD COLUMN IF NOT EXISTS revoked_at TIMESTAMPTZ NULL;

ALTER TABLE logbook_credential_enrollment_tokens
    ALTER COLUMN token_prefix TYPE VARCHAR(32);