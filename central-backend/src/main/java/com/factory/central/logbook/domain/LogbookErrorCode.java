package com.factory.central.logbook.domain;

public final class LogbookErrorCode {

    public static final String VALIDATION_FAILED = "VALIDATION_FAILED";
    public static final String INVALID_PARAMETER = "INVALID_PARAMETER";
    public static final String LINE_NOT_FOUND = "LINE_NOT_FOUND";
    public static final String LINE_NOT_ACTIVE = "LINE_NOT_ACTIVE";
    public static final String LINE_ARCHIVED = "LINE_ARCHIVED";
    public static final String EQUIPMENT_NOT_FOUND = "EQUIPMENT_NOT_FOUND";
    public static final String PARAMETER_NOT_FOUND = "PARAMETER_NOT_FOUND";
    public static final String ACTOR_NOT_FOUND = "ACTOR_NOT_FOUND";
    public static final String CREDENTIAL_NOT_FOUND = "CREDENTIAL_NOT_FOUND";
    public static final String LINKED_TAG_NOT_FOUND = "LINKED_TAG_NOT_FOUND";
    public static final String LINKED_TAG_SCOPE_MISMATCH = "LINKED_TAG_SCOPE_MISMATCH";
    public static final String PARAMETER_BOUNDS_INVALID = "PARAMETER_BOUNDS_INVALID";
    public static final String CATALOG_FILE_EMPTY = "CATALOG_FILE_EMPTY";
    public static final String CATALOG_FILE_INVALID = "CATALOG_FILE_INVALID";
    public static final String CATALOG_FILE_TOO_LARGE = "CATALOG_FILE_TOO_LARGE";
    public static final String CATALOG_INVALID_HEADERS = "CATALOG_INVALID_HEADERS";
    public static final String CATALOG_EMPTY_DATA = "CATALOG_EMPTY_DATA";
    public static final String CATALOG_ZIP_BOMB_REJECTED = "CATALOG_ZIP_BOMB_REJECTED";
    public static final String CATALOG_ROW_LIMIT_EXCEEDED = "CATALOG_ROW_LIMIT_EXCEEDED";
    public static final String CATALOG_VALIDATION_FAILED = "CATALOG_VALIDATION_FAILED";
    public static final String ENROLLMENT_TOKEN_INVALID = "ENROLLMENT_TOKEN_INVALID";
    public static final String ENROLLMENT_TOKEN_CONSUMED = "ENROLLMENT_TOKEN_CONSUMED";
    public static final String ENROLLMENT_TOKEN_EXPIRED = "ENROLLMENT_TOKEN_EXPIRED";
    public static final String ACTOR_DISABLED = "ACTOR_DISABLED";
    public static final String WEBAUTHN_CHALLENGE_MISSING = "WEBAUTHN_CHALLENGE_MISSING";
    public static final String WEBAUTHN_CHALLENGE_EXPIRED = "WEBAUTHN_CHALLENGE_EXPIRED";
    public static final String WEBAUTHN_ORIGIN_MISMATCH = "WEBAUTHN_ORIGIN_MISMATCH";
    public static final String WEBAUTHN_RP_ID_MISMATCH = "WEBAUTHN_RP_ID_MISMATCH";
    public static final String WEBAUTHN_CHALLENGE_MISMATCH = "WEBAUTHN_CHALLENGE_MISMATCH";
    public static final String WEBAUTHN_USER_VERIFICATION_REQUIRED = "WEBAUTHN_USER_VERIFICATION_REQUIRED";
    public static final String WEBAUTHN_ATTESTATION_INVALID = "WEBAUTHN_ATTESTATION_INVALID";
    public static final String WEBAUTHN_CREDENTIAL_EXISTS = "WEBAUTHN_CREDENTIAL_EXISTS";
    public static final String WEBAUTHN_SIGN_COUNT_INVALID = "WEBAUTHN_SIGN_COUNT_INVALID";
    public static final String WEBAUTHN_SIGN_COUNT_REGRESSION = "WEBAUTHN_SIGN_COUNT_REGRESSION";
    public static final String WEBAUTHN_CHALLENGE_REPLAYED = "WEBAUTHN_CHALLENGE_REPLAYED";
    public static final String WEBAUTHN_ASSERTION_INVALID = "WEBAUTHN_ASSERTION_INVALID";
    public static final String WEBAUTHN_SIGNATURE_INVALID = "WEBAUTHN_SIGNATURE_INVALID";
    public static final String ROUND_STEP_UP_REQUIRED = "ROUND_STEP_UP_REQUIRED";
    public static final String ROUND_STEP_UP_INVALID = "ROUND_STEP_UP_INVALID";
    public static final String ROUND_STEP_UP_EXPIRED = "ROUND_STEP_UP_EXPIRED";
    public static final String ROUND_STEP_UP_MISMATCH = "ROUND_STEP_UP_MISMATCH";
    public static final String EQUIPMENT_INACTIVE = "EQUIPMENT_INACTIVE";
    public static final String PARAMETER_INACTIVE = "PARAMETER_INACTIVE";
    public static final String PARAMETER_EQUIPMENT_MISMATCH = "PARAMETER_EQUIPMENT_MISMATCH";
    public static final String EMPTY_READING_SUBMISSION = "EMPTY_READING_SUBMISSION";
    public static final String INVALID_NUMERIC_VALUE = "INVALID_NUMERIC_VALUE";
    public static final String IDEMPOTENCY_KEY_CONFLICT = "IDEMPOTENCY_KEY_CONFLICT";
    public static final String EVIDENCE_UNSUPPORTED_MEDIA_TYPE = "EVIDENCE_UNSUPPORTED_MEDIA_TYPE";
    public static final String EVIDENCE_DIMENSIONS_EXCEEDED = "EVIDENCE_DIMENSIONS_EXCEEDED";
    public static final String EVIDENCE_IMAGE_CORRUPT = "EVIDENCE_IMAGE_CORRUPT";
    public static final String EVIDENCE_FILE_TOO_LARGE = "EVIDENCE_FILE_TOO_LARGE";
    public static final String EVIDENCE_PROCESSOR_BUSY = "EVIDENCE_PROCESSOR_BUSY";
    public static final String EVIDENCE_STORAGE_UNAVAILABLE = "EVIDENCE_STORAGE_UNAVAILABLE";
    public static final String EVIDENCE_NOT_FOUND = "EVIDENCE_NOT_FOUND";
    public static final String READING_NOT_FOUND = "READING_NOT_FOUND";
    public static final String QR_BATCH_LIMIT_EXCEEDED = "QR_BATCH_LIMIT_EXCEEDED";
    public static final String QR_BATCH_EMPTY = "QR_BATCH_EMPTY";
    public static final String QR_GENERATION_FAILED = "QR_GENERATION_FAILED";

    private LogbookErrorCode() {}
}