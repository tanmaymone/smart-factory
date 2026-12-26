package com.factory.central.access;

import java.sql.SQLException;
import java.util.List;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice(
        basePackageClasses = {
            ActorAdminController.class,
            AuthController.class,
            EdgeCredentialController.class,
            com.factory.central.access.biometric.web.AuthBiometricLoginController.class,
            com.factory.central.access.biometric.web.AuthBiometricEnrollController.class,
            com.factory.central.access.biometric.web.BiometricAdminController.class
        })
public class AccessExceptionHandler {

    @ExceptionHandler(AccessException.class)
    public ResponseEntity<AccessErrorResponse> handleAccess(AccessException ex) {
        return ResponseEntity.status(ex.getStatus())
                .body(AccessErrorResponse.of(ex.getCode(), ex.getMessage(), ex.getFieldErrors()));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<AccessErrorResponse> handleValidation(MethodArgumentNotValidException ex) {
        List<AccessErrorResponse.FieldErrorDetail> fields = ex.getBindingResult().getFieldErrors().stream()
                .map(err -> new AccessErrorResponse.FieldErrorDetail(err.getField(), err.getDefaultMessage()))
                .toList();
        return ResponseEntity.badRequest()
                .body(AccessErrorResponse.of(
                        AccessErrorCode.VALIDATION_FAILED, "Request validation failed", fields));
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<AccessErrorResponse> handleUnreadable(HttpMessageNotReadableException ex) {
        return ResponseEntity.badRequest()
                .body(AccessErrorResponse.of(AccessErrorCode.VALIDATION_FAILED, "Malformed or unreadable request body"));
    }

    @ExceptionHandler(DataAccessException.class)
    public ResponseEntity<AccessErrorResponse> handleDataAccess(DataAccessException ex) {
        SQLException sql = findSql(ex);
        String sqlState = sql == null ? null : sql.getSQLState();
        if ("57014".equals(sqlState) || ex instanceof org.springframework.dao.QueryTimeoutException) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .body(AccessErrorResponse.of(AccessErrorCode.QUERY_TIMEOUT, "Query timed out"));
        }
        String constraint = constraintName(sql);
        String message = sql == null ? null : sql.getMessage();
        if ("23505".equals(sqlState)
                && (containsIgnoreCase(constraint, "credential_id")
                        || containsIgnoreCase(message, "credential_id")
                        || containsIgnoreCase(constraint, "actor_webauthn")
                        || containsIgnoreCase(message, "actor_webauthn"))) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(AccessErrorResponse.of(
                            AccessErrorCode.WEBAUTHN_CREDENTIAL_EXISTS, "WebAuthn credential already registered"));
        }
        if ("23505".equals(sqlState)) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(AccessErrorResponse.of(AccessErrorCode.VALIDATION_FAILED, "Duplicate access record"));
        }
        if ("23514".equals(sqlState)
                && (containsIgnoreCase(constraint, "ck_actor_webauthn_sign_count")
                        || containsIgnoreCase(message, "ck_actor_webauthn_sign_count"))) {
            return ResponseEntity.badRequest()
                    .body(AccessErrorResponse.of(
                            AccessErrorCode.WEBAUTHN_SIGN_COUNT_INVALID, "WebAuthn sign count must not be negative"));
        }
        if ("23514".equals(sqlState)
                && (containsIgnoreCase(constraint, "ck_actors_role")
                        || containsIgnoreCase(message, "ck_actors_role"))) {
            return ResponseEntity.status(HttpStatus.UNPROCESSABLE_ENTITY)
                    .body(AccessErrorResponse.of(
                            AccessErrorCode.ROLE_NOT_ASSIGNABLE,
                            "role must be VIEWER, OPERATOR, SUPERVISOR, or ONBOARDING_ADMIN"));
        }
        if ("23514".equals(sqlState)) {
            return ResponseEntity.badRequest()
                    .body(AccessErrorResponse.of(AccessErrorCode.VALIDATION_FAILED, "Access constraint violated"));
        }
        throw ex;
    }

    private static SQLException findSql(Throwable ex) {
        Throwable current = ex;
        for (int depth = 0; depth < 16 && current != null; depth++) {
            if (current instanceof SQLException sql) {
                return sql;
            }
            current = current.getCause();
        }
        return null;
    }

    private static String constraintName(SQLException sql) {
        if (sql == null) {
            return null;
        }
        try {
            Object server = sql.getClass().getMethod("getServerErrorMessage").invoke(sql);
            if (server == null) {
                return null;
            }
            Object constraint = server.getClass().getMethod("getConstraint").invoke(server);
            return constraint == null ? null : constraint.toString();
        } catch (ReflectiveOperationException ignored) {
            return null;
        }
    }

    private static boolean containsIgnoreCase(String value, String needle) {
        return value != null && needle != null && value.toLowerCase().contains(needle.toLowerCase());
    }
}
