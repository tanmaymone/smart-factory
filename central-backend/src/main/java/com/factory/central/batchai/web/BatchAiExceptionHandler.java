package com.factory.central.batchai.web;

import com.factory.central.batchai.domain.BatchAiErrorCode;
import com.factory.central.batchai.domain.BatchAiErrorResponse;
import com.factory.central.batchai.domain.BatchAiException;
import java.sql.SQLException;
import java.util.List;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

@RestControllerAdvice(
        basePackageClasses = {
            BatchPhaseSummaryController.class,
            GoldenBatchProfileController.class,
            BatchDriftController.class,
            BatchSuggestionController.class
        })
public class BatchAiExceptionHandler {

    @ExceptionHandler(BatchAiException.class)
    public ResponseEntity<BatchAiErrorResponse> handleBatchAi(BatchAiException ex) {
        return ResponseEntity.status(ex.getStatus())
                .body(BatchAiErrorResponse.of(ex.getCode(), ex.getMessage(), ex.getFieldErrors(), ex.getDetails()));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<BatchAiErrorResponse> handleValidation(MethodArgumentNotValidException ex) {
        List<BatchAiErrorResponse.FieldErrorDetail> fields = ex.getBindingResult().getFieldErrors().stream()
                .map(err -> new BatchAiErrorResponse.FieldErrorDetail(err.getField(), err.getDefaultMessage()))
                .toList();
        return ResponseEntity.badRequest()
                .body(BatchAiErrorResponse.of(BatchAiErrorCode.VALIDATION_FAILED, "Request validation failed", fields));
    }

    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<BatchAiErrorResponse> handleMissingParam(MissingServletRequestParameterException ex) {
        String name = ex.getParameterName() == null ? "parameter" : ex.getParameterName();
        return ResponseEntity.badRequest()
                .body(BatchAiErrorResponse.of(
                        BatchAiErrorCode.VALIDATION_FAILED,
                        "Request validation failed",
                        List.of(new BatchAiErrorResponse.FieldErrorDetail(name, "must not be blank"))));
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<BatchAiErrorResponse> handleTypeMismatch(MethodArgumentTypeMismatchException ex) {
        String name = ex.getName() == null ? "parameter" : ex.getName();
        return ResponseEntity.badRequest()
                .body(BatchAiErrorResponse.of(
                        BatchAiErrorCode.INVALID_PARAMETER,
                        "Invalid value for parameter '" + name + "'",
                        List.of(new BatchAiErrorResponse.FieldErrorDetail(name, "must be a valid value"))));
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<BatchAiErrorResponse> handleUnreadable(HttpMessageNotReadableException ex) {
        return ResponseEntity.badRequest()
                .body(BatchAiErrorResponse.of(BatchAiErrorCode.VALIDATION_FAILED, "Malformed or unreadable request body"));
    }

    @ExceptionHandler(DataAccessException.class)
    public ResponseEntity<BatchAiErrorResponse> handleDataAccess(DataAccessException ex) {
        SQLException sql = findSql(ex);
        if (isQueryTimeout(ex, sql)) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .body(BatchAiErrorResponse.of(BatchAiErrorCode.QUERY_TIMEOUT, "Query timed out"));
        }
        String message = constraintMessage(sql);
        if (message == null) {
            throw ex;
        }
        if (message.contains("uq_golden_profile_version_name")) {
            return conflict(BatchAiErrorCode.GOLDEN_PROFILE_NAME_EXISTS, "Golden profile name already exists");
        }
        if (message.contains("uq_golden_profile_active_per_version")) {
            return conflict(BatchAiErrorCode.GOLDEN_PROFILE_ACTIVE_CONFLICT, "Active golden profile already exists");
        }
        throw ex;
    }

    private static String constraintMessage(SQLException sql) {
        if (sql == null) {
            return null;
        }
        String constraint = constraintName(sql);
        if (constraint != null) {
            return constraint.toLowerCase();
        }
        return sql.getMessage() == null ? null : sql.getMessage().toLowerCase();
    }

    private static boolean isQueryTimeout(DataAccessException ex, SQLException sql) {
        if (sql != null && "57014".equals(sql.getSQLState())) {
            return true;
        }
        return ex instanceof org.springframework.dao.QueryTimeoutException;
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

    private static ResponseEntity<BatchAiErrorResponse> conflict(String code, String message) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(BatchAiErrorResponse.of(code, message));
    }
}