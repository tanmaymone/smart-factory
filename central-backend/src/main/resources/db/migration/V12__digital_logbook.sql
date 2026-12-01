-- M5.1: Digital logbook catalog, WebAuthn field credentials, enrollment tokens

CREATE TABLE logbook_area (
    id          UUID         PRIMARY KEY,
    site_id     VARCHAR(64)  NOT NULL,
    line_id     VARCHAR(64)  NOT NULL,
    name        VARCHAR(128) NOT NULL,
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT fk_logbook_area_line
        FOREIGN KEY (site_id, line_id) REFERENCES lines (site_id, id) ON DELETE CASCADE,
    CONSTRAINT uq_logbook_area_site_line_name
        UNIQUE (site_id, line_id, name)
);

CREATE INDEX idx_logbook_area_site_line ON logbook_area (site_id, line_id);

CREATE TABLE logbook_equipment (
    id          UUID         PRIMARY KEY,
    site_id     VARCHAR(64)  NOT NULL,
    line_id     VARCHAR(64)  NOT NULL,
    area_id     UUID,
    business_id VARCHAR(128) NOT NULL,
    qr_token    UUID         NOT NULL,
    active      BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT fk_logbook_equipment_line
        FOREIGN KEY (site_id, line_id) REFERENCES lines (site_id, id) ON DELETE CASCADE,
    CONSTRAINT fk_logbook_equipment_area
        FOREIGN KEY (area_id) REFERENCES logbook_area (id) ON DELETE SET NULL,
    CONSTRAINT uq_logbook_equipment_site_line_business
        UNIQUE (site_id, line_id, business_id),
    CONSTRAINT uq_logbook_equipment_qr_token
        UNIQUE (qr_token)
);

CREATE INDEX idx_logbook_equipment_site_line_active
    ON logbook_equipment (site_id, line_id, active);

CREATE TABLE logbook_parameter (
    id                 UUID PRIMARY KEY,
    equipment_id       UUID NOT NULL,
    name               VARCHAR(128) NOT NULL,
    unit               VARCHAR(64),
    min_value          DOUBLE PRECISION,
    max_value          DOUBLE PRECISION,
    active             BOOLEAN NOT NULL DEFAULT TRUE,
    linked_tag_id      UUID,
    discrepancy_delta  DOUBLE PRECISION,
    created_at         TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at         TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT fk_logbook_parameter_equipment
        FOREIGN KEY (equipment_id) REFERENCES logbook_equipment (id) ON DELETE CASCADE,
    CONSTRAINT fk_logbook_parameter_linked_tag
        FOREIGN KEY (linked_tag_id) REFERENCES tag_mappings (id) ON DELETE SET NULL,
    CONSTRAINT uq_logbook_parameter_equipment_name
        UNIQUE (equipment_id, name),
    CONSTRAINT ck_logbook_parameter_bounds
        CHECK (min_value IS NULL OR max_value IS NULL OR min_value < max_value),
    CONSTRAINT ck_logbook_parameter_discrepancy_delta
        CHECK (discrepancy_delta IS NULL OR discrepancy_delta > 0)
);

CREATE INDEX idx_logbook_parameter_equipment_active
    ON logbook_parameter (equipment_id, active);

CREATE INDEX idx_logbook_parameter_linked_tag
    ON logbook_parameter (linked_tag_id)
    WHERE linked_tag_id IS NOT NULL;

CREATE TABLE actor_webauthn_credentials (
    id               UUID PRIMARY KEY,
    actor_id         VARCHAR(255) NOT NULL,
    user_handle      BYTEA        NOT NULL,
    credential_id    BYTEA        NOT NULL,
    public_key_cose  BYTEA        NOT NULL,
    sign_count       BIGINT       NOT NULL DEFAULT 0,
    transports       VARCHAR(255),
    label            VARCHAR(128),
    created_at       TIMESTAMPTZ  NOT NULL DEFAULT now(),
    last_used_at     TIMESTAMPTZ,
    CONSTRAINT fk_actor_webauthn_actor
        FOREIGN KEY (actor_id) REFERENCES actors (actor_id) ON DELETE CASCADE,
    CONSTRAINT uq_actor_webauthn_credential_id
        UNIQUE (credential_id),
    CONSTRAINT ck_actor_webauthn_user_handle_len
        CHECK (octet_length(user_handle) BETWEEN 16 AND 64),
    CONSTRAINT ck_actor_webauthn_sign_count
        CHECK (sign_count >= 0)
);

CREATE INDEX idx_actor_webauthn_actor_id ON actor_webauthn_credentials (actor_id);

CREATE INDEX idx_actor_webauthn_user_handle ON actor_webauthn_credentials (user_handle);

CREATE TABLE actor_face_reference (
    actor_id     VARCHAR(255) PRIMARY KEY,
    object_key   VARCHAR(512) NOT NULL,
    content_type VARCHAR(64)  NOT NULL,
    sha256_hex   VARCHAR(64)  NOT NULL,
    updated_by   VARCHAR(255) NOT NULL,
    updated_at   TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT fk_actor_face_ref_actor
        FOREIGN KEY (actor_id) REFERENCES actors (actor_id) ON DELETE CASCADE
);

CREATE TABLE logbook_credential_enrollment_tokens (
    id                    UUID PRIMARY KEY,
    actor_id              VARCHAR(255) NOT NULL,
    token_hash            VARCHAR(64)  NOT NULL,
    token_prefix          VARCHAR(16)  NOT NULL,
    issued_by             VARCHAR(255) NOT NULL,
    pending_challenge     BYTEA,
    pending_user_handle   BYTEA,
    challenge_expires_at  TIMESTAMPTZ,
    created_at            TIMESTAMPTZ  NOT NULL DEFAULT now(),
    expires_at            TIMESTAMPTZ  NOT NULL,
    consumed_at           TIMESTAMPTZ,
    CONSTRAINT fk_logbook_enroll_token_actor
        FOREIGN KEY (actor_id) REFERENCES actors (actor_id) ON DELETE CASCADE,
    CONSTRAINT uq_logbook_enroll_token_hash
        UNIQUE (token_hash),
    CONSTRAINT ck_logbook_enroll_token_expiry
        CHECK (expires_at > created_at)
);

CREATE INDEX idx_logbook_enroll_token_actor_active
    ON logbook_credential_enrollment_tokens (actor_id, expires_at)
    WHERE consumed_at IS NULL;