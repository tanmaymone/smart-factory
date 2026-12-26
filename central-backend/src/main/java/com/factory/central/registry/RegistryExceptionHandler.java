package com.factory.central.registry;

import java.sql.SQLException;
import java.util.List;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

@RestControllerAdvice(basePackageClasses = TagRegistryController.class)
public class RegistryExceptionHandler {

    private static final String UNIQUE_TAG_CONSTRAINT = "uq_tag_mappings_site_line_code";
    private static final String TAG_LINE_FK = "fk_tag_mappings_line";
    private static final int CAUSE_DEPTH = 16;

    @ExceptionHandler(RegistryException.class)
    public ResponseEntity<RegistryErrorResponse> handleRegistry(RegistryException ex) {
        return ResponseEntity.status(ex.getStatus())
                .body(RegistryErrorResponse.of(ex.getCode(), ex.getMessage(), ex.getFieldErrors()));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<RegistryErrorResponse> handleValidation(MethodArgumentNotValidException ex) {
        List<RegistryErrorResponse.FieldErrorDetail> fields = ex.getBindingResult().getFieldErrors().stream()
                .map(err -> new RegistryErrorResponse.FieldErrorDetail(err.getField(), err.getDefaultMessage()))
                .toList();
        return ResponseEntity.badRequest()
                .body(RegistryErrorResponse.of(
                        RegistryErrorCode.VALIDATION_FAILED, "Request validation failed", fields));
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<RegistryErrorResponse> handleTypeMismatch(MethodArgumentTypeMismatchException ex) {
        String name = ex.getName() == null ? "parameter" : ex.getName();
        return ResponseEntity.badRequest()
                .body(RegistryErrorResponse.of(
                        RegistryErrorCode.INVALID_PARAMETER,
                        "Invalid value for parameter '" + name + "'",
                        List.of(new RegistryErrorResponse.FieldErrorDetail(
                                name, "must be a valid " + expectedType(ex)))));
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<RegistryErrorResponse> handleUnreadable(HttpMessageNotReadableException ex) {
        return ResponseEntity.badRequest()
                .body(RegistryErrorResponse.of(
                        RegistryErrorCode.VALIDATION_FAILED, "Malformed or unreadable request body"));
    }

    @ExceptionHandler(DataAccessException.class)
    public ResponseEntity<RegistryErrorResponse> handleDataAccess(DataAccessException ex) {
        SQLException sql = findSql(ex);
        if (sql != null) {
            String sqlState = sql.getSQLState();
            String constraint = constraintName(sql);
            String message = sql.getMessage();
            if ("23505".equals(sqlState)
                    && (containsIgnoreCase(constraint, UNIQUE_TAG_CONSTRAINT)
                            || containsIgnoreCase(message, UNIQUE_TAG_CONSTRAINT))) {
                return ResponseEntity.status(HttpStatus.CONFLICT)
                        .body(RegistryErrorResponse.of(
                                RegistryErrorCode.TAG_CODE_EXISTS, "Tag code already exists for site/line"));
            }
            if ("57014".equals(sqlState) || ex instanceof org.springframework.dao.QueryTimeoutException) {
                return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                        .body(RegistryErrorResponse.of(RegistryErrorCode.QUERY_TIMEOUT, "Query timed out"));
            }
            if ("23503".equals(sqlState)) {
                if (containsIgnoreCase(constraint, TAG_LINE_FK)
                        || containsIgnoreCase(message, TAG_LINE_FK)
                        || containsIgnoreCase(message, "tag_mappings")) {
                    return ResponseEntity.status(HttpStatus.NOT_FOUND)
                            .body(RegistryErrorResponse.of(
                                    RegistryErrorCode.LINE_NOT_FOUND, "Line not found"));
                }
                return ResponseEntity.status(HttpStatus.NOT_FOUND)
                        .body(RegistryErrorResponse.of(
                                RegistryErrorCode.SITE_NOT_FOUND, "Site not found"));
            }
        }
        if (ex instanceof org.springframework.dao.QueryTimeoutException) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .body(RegistryErrorResponse.of(RegistryErrorCode.QUERY_TIMEOUT, "Query timed out"));
        }
        throw ex;
    }

    private static SQLException findSql(Throwable ex) {
        Throwable current = ex;
        for (int depth = 0; depth < CAUSE_DEPTH && current != null; depth++) {
            if (current instanceof SQLException sql) {
                return sql;
            }
            current = current.getCause();
        }
        return null;
    }

    private static String constraintName(SQLException sql) {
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

    private static String expectedType(MethodArgumentTypeMismatchException ex) {
        Class<?> required = ex.getRequiredType();
        if (required == null) {
            return "value";
        }
        if (required.isEnum()) {
            return required.getSimpleName() + " enum";
        }
        return required.getSimpleName();
    }
}
