package com.factory.central.logbook.support;

import com.factory.central.access.AccessErrorCode;
import com.factory.central.access.AccessException;
import com.factory.central.logbook.domain.LogbookErrorCode;
import com.factory.central.logbook.domain.LogbookException;
import org.springframework.http.HttpStatus;

public final class AccessExceptionMapper {

    private AccessExceptionMapper() {}

    public static RuntimeException toLogbook(AccessException ex) {
        String code = ex.getCode();
        HttpStatus status = ex.getStatus();
        if (AccessErrorCode.ACCOUNT_DISABLED.equals(code)) {
            return new LogbookException(LogbookErrorCode.ACTOR_DISABLED, ex.getMessage(), HttpStatus.FORBIDDEN);
        }
        if (AccessErrorCode.INVALID_CREDENTIALS.equals(code)) {
            return new LogbookException(LogbookErrorCode.ACTOR_NOT_FOUND, "Actor not found", HttpStatus.NOT_FOUND);
        }
        if (AccessErrorCode.CREDENTIAL_NOT_FOUND.equals(code)) {
            return new LogbookException(LogbookErrorCode.CREDENTIAL_NOT_FOUND, ex.getMessage(), status);
        }
        String logbookCode = mapWebAuthnAndEnrollment(code);
        if (logbookCode != null) {
            return new LogbookException(logbookCode, ex.getMessage(), status);
        }
        return ex;
    }

    private static String mapWebAuthnAndEnrollment(String code) {
        return switch (code) {
            case AccessErrorCode.WEBAUTHN_CHALLENGE_MISSING -> LogbookErrorCode.WEBAUTHN_CHALLENGE_MISSING;
            case AccessErrorCode.WEBAUTHN_CHALLENGE_EXPIRED -> LogbookErrorCode.WEBAUTHN_CHALLENGE_EXPIRED;
            case AccessErrorCode.WEBAUTHN_CHALLENGE_REPLAYED -> LogbookErrorCode.WEBAUTHN_CHALLENGE_REPLAYED;
            case AccessErrorCode.WEBAUTHN_CHALLENGE_MISMATCH -> LogbookErrorCode.WEBAUTHN_CHALLENGE_MISMATCH;
            case AccessErrorCode.WEBAUTHN_ORIGIN_MISMATCH -> LogbookErrorCode.WEBAUTHN_ORIGIN_MISMATCH;
            case AccessErrorCode.WEBAUTHN_RP_ID_MISMATCH -> LogbookErrorCode.WEBAUTHN_RP_ID_MISMATCH;
            case AccessErrorCode.WEBAUTHN_USER_VERIFICATION_REQUIRED ->
                    LogbookErrorCode.WEBAUTHN_USER_VERIFICATION_REQUIRED;
            case AccessErrorCode.WEBAUTHN_ATTESTATION_INVALID -> LogbookErrorCode.WEBAUTHN_ATTESTATION_INVALID;
            case AccessErrorCode.WEBAUTHN_ASSERTION_INVALID -> LogbookErrorCode.WEBAUTHN_ASSERTION_INVALID;
            case AccessErrorCode.WEBAUTHN_SIGNATURE_INVALID -> LogbookErrorCode.WEBAUTHN_SIGNATURE_INVALID;
            case AccessErrorCode.WEBAUTHN_CREDENTIAL_EXISTS -> LogbookErrorCode.WEBAUTHN_CREDENTIAL_EXISTS;
            case AccessErrorCode.WEBAUTHN_SIGN_COUNT_INVALID -> LogbookErrorCode.WEBAUTHN_SIGN_COUNT_INVALID;
            case AccessErrorCode.WEBAUTHN_SIGN_COUNT_REGRESSION -> LogbookErrorCode.WEBAUTHN_SIGN_COUNT_REGRESSION;
            case AccessErrorCode.ENROLLMENT_TOKEN_INVALID -> LogbookErrorCode.ENROLLMENT_TOKEN_INVALID;
            case AccessErrorCode.ENROLLMENT_TOKEN_CONSUMED -> LogbookErrorCode.ENROLLMENT_TOKEN_CONSUMED;
            case AccessErrorCode.ENROLLMENT_TOKEN_EXPIRED -> LogbookErrorCode.ENROLLMENT_TOKEN_EXPIRED;
            case AccessErrorCode.ENROLLMENT_TOKEN_PURPOSE_MISMATCH -> LogbookErrorCode.ENROLLMENT_TOKEN_INVALID;
            case AccessErrorCode.VALIDATION_FAILED -> LogbookErrorCode.INVALID_PARAMETER;
            default -> null;
        };
    }
}