package com.factory.central.access;

public final class AccessErrorCode {

    public static final String UNAUTHENTICATED = "UNAUTHENTICATED";
    public static final String FORBIDDEN = "FORBIDDEN";
    public static final String ACCESS_CHECK_FAILED = "ACCESS_CHECK_FAILED";
    public static final String VALIDATION_FAILED = "VALIDATION_FAILED";
    public static final String ROLE_NOT_ASSIGNABLE = "ROLE_NOT_ASSIGNABLE";
    public static final String INVALID_CREDENTIALS = "INVALID_CREDENTIALS";
    public static final String ACCOUNT_DISABLED = "ACCOUNT_DISABLED";
    public static final String EDGE_SITE_FORBIDDEN = "EDGE_SITE_FORBIDDEN";
    public static final String PASSWORD_REQUIRED = "PASSWORD_REQUIRED";
    public static final String SITE_NOT_FOUND = "SITE_NOT_FOUND";
    public static final String CREDENTIAL_NOT_FOUND = "CREDENTIAL_NOT_FOUND";
    public static final String CSRF_TOKEN_INVALID = "CSRF_TOKEN_INVALID";
    public static final String LAST_ONBOARDING_ADMIN = "LAST_ONBOARDING_ADMIN";
    public static final String SELF_LOCKOUT = "SELF_LOCKOUT";
    public static final String PASSWORD_LOGIN_DISABLED = "PASSWORD_LOGIN_DISABLED";

    public static final String WEBAUTHN_CHALLENGE_MISSING = "WEBAUTHN_CHALLENGE_MISSING";
    public static final String WEBAUTHN_CHALLENGE_EXPIRED = "WEBAUTHN_CHALLENGE_EXPIRED";
    public static final String WEBAUTHN_CHALLENGE_REPLAYED = "WEBAUTHN_CHALLENGE_REPLAYED";
    public static final String WEBAUTHN_CHALLENGE_MISMATCH = "WEBAUTHN_CHALLENGE_MISMATCH";
    public static final String WEBAUTHN_ORIGIN_MISMATCH = "WEBAUTHN_ORIGIN_MISMATCH";
    public static final String WEBAUTHN_RP_ID_MISMATCH = "WEBAUTHN_RP_ID_MISMATCH";
    public static final String WEBAUTHN_USER_VERIFICATION_REQUIRED = "WEBAUTHN_USER_VERIFICATION_REQUIRED";
    public static final String WEBAUTHN_ATTESTATION_INVALID = "WEBAUTHN_ATTESTATION_INVALID";
    public static final String WEBAUTHN_ASSERTION_INVALID = "WEBAUTHN_ASSERTION_INVALID";
    public static final String WEBAUTHN_SIGNATURE_INVALID = "WEBAUTHN_SIGNATURE_INVALID";
    public static final String WEBAUTHN_CREDENTIAL_UNKNOWN = "WEBAUTHN_CREDENTIAL_UNKNOWN";
    public static final String WEBAUTHN_CREDENTIAL_EXISTS = "WEBAUTHN_CREDENTIAL_EXISTS";
    public static final String WEBAUTHN_SIGN_COUNT_INVALID = "WEBAUTHN_SIGN_COUNT_INVALID";
    public static final String WEBAUTHN_SIGN_COUNT_REGRESSION = "WEBAUTHN_SIGN_COUNT_REGRESSION";

    public static final String FACE_REFERENCE_MISSING = "FACE_REFERENCE_MISSING";
    public static final String FACE_MISMATCH = "FACE_MISMATCH";
    public static final String FACE_BELOW_THRESHOLD = "FACE_BELOW_THRESHOLD";
    public static final String FACE_CHALLENGE_MISSING = "FACE_CHALLENGE_MISSING";
    public static final String FACE_CHALLENGE_EXPIRED = "FACE_CHALLENGE_EXPIRED";
    public static final String FACE_CHALLENGE_REPLAYED = "FACE_CHALLENGE_REPLAYED";
    public static final String FACE_CHALLENGE_MISMATCH = "FACE_CHALLENGE_MISMATCH";
    public static final String FACE_PROVIDER_UNAVAILABLE = "FACE_PROVIDER_UNAVAILABLE";
    public static final String FACE_PROVIDER_TIMEOUT = "FACE_PROVIDER_TIMEOUT";

    public static final String ENROLLMENT_TOKEN_INVALID = "ENROLLMENT_TOKEN_INVALID";
    public static final String ENROLLMENT_TOKEN_REVOKED = "ENROLLMENT_TOKEN_REVOKED";
    public static final String ENROLLMENT_TOKEN_CONSUMED = "ENROLLMENT_TOKEN_CONSUMED";
    public static final String ENROLLMENT_TOKEN_EXPIRED = "ENROLLMENT_TOKEN_EXPIRED";
    public static final String ENROLLMENT_TOKEN_PURPOSE_MISMATCH = "ENROLLMENT_TOKEN_PURPOSE_MISMATCH";
    public static final String QUERY_TIMEOUT = "QUERY_TIMEOUT";

    private AccessErrorCode() {}
}
