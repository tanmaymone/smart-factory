package com.factory.central.logbook.web;

import com.factory.central.exportgate.ExportBusyException;
import com.factory.central.exportgate.ExportBusyWebSupport;
import com.factory.central.logbook.domain.LogbookErrorCode;
import com.factory.central.logbook.domain.LogbookErrorResponse;
import com.factory.central.logbook.domain.LogbookException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.sql.SQLException;
import java.util.List;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartException;

@RestControllerAdvice(basePackageClasses = {
        LogbookEquipmentController.class, LogbookCatalogAdminController.class,
        LogbookFieldCredentialAdminController.class, LogbookFieldCredentialRegistrationController.class,
        LogbookFieldAuthController.class, LogbookReadingController.class, LogbookQrAdminController.class,
        LogbookMonitorController.class, LogbookExportAdminController.class, LogbookCorrectionController.class,
        LogbookCorrectionAdminController.class, LogbookAssignmentAdminController.class,
        LogbookAuditAdminController.class, LogbookShiftTimelineController.class
})
public class LogbookExceptionHandler {

    @ExceptionHandler(LogbookException.class)
    public ResponseEntity<LogbookErrorResponse> handleLogbook(LogbookException ex) {
        return ResponseEntity.status(ex.getStatus())
                .body(LogbookErrorResponse.of(ex.getCode(), ex.getMessage(), ex.getFieldErrors()));
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<LogbookErrorResponse> handleMaxUpload(
            MaxUploadSizeExceededException ex, HttpServletRequest request) {
        String path = request == null ? "" : request.getRequestURI();
        boolean evidence = path != null && path.contains("/api/logbook/readings") && !path.contains("/admin/");
        return ResponseEntity.status(HttpStatus.PAYLOAD_TOO_LARGE)
                .body(LogbookErrorResponse.of(
                        evidence ? LogbookErrorCode.EVIDENCE_FILE_TOO_LARGE : LogbookErrorCode.CATALOG_FILE_TOO_LARGE,
                        evidence ? "Evidence file exceeds maximum upload size" : "Catalog file exceeds maximum upload size"));
    }

    @ExceptionHandler(MultipartException.class)
    public ResponseEntity<LogbookErrorResponse> handleMultipart(MultipartException ex) {
        return ResponseEntity.badRequest()
                .body(LogbookErrorResponse.of(LogbookErrorCode.VALIDATION_FAILED, "Multipart request is invalid"));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<LogbookErrorResponse> handleValidation(MethodArgumentNotValidException ex) {
        List<LogbookErrorResponse.FieldErrorDetail> fields = ex.getBindingResult().getFieldErrors().stream()
                .map(err -> new LogbookErrorResponse.FieldErrorDetail(err.getField(), err.getDefaultMessage()))
                .toList();
        return ResponseEntity.badRequest()
                .body(LogbookErrorResponse.of(LogbookErrorCode.VALIDATION_FAILED, "Request validation failed", fields));
    }

    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<LogbookErrorResponse> handleMissingParam(MissingServletRequestParameterException ex) {
        String name = ex.getParameterName() == null ? "parameter" : ex.getParameterName();
        return ResponseEntity.badRequest()
                .body(LogbookErrorResponse.of(
                        LogbookErrorCode.VALIDATION_FAILED,
                        "Request validation failed",
                        List.of(new LogbookErrorResponse.FieldErrorDetail(name, "must not be blank"))));
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<LogbookErrorResponse> handleTypeMismatch(MethodArgumentTypeMismatchException ex) {
        String name = ex.getName() == null ? "parameter" : ex.getName();
        return ResponseEntity.badRequest()
                .body(LogbookErrorResponse.of(
                        LogbookErrorCode.INVALID_PARAMETER,
                        "Invalid value for parameter '" + name + "'",
                        List.of(new LogbookErrorResponse.FieldErrorDetail(name, "must be a valid value"))));
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<LogbookErrorResponse> handleUnreadable(HttpMessageNotReadableException ex) {
        return ResponseEntity.badRequest()
                .body(LogbookErrorResponse.of(LogbookErrorCode.VALIDATION_FAILED, "Malformed or unreadable request body"));
    }

    @ExceptionHandler(ExportBusyException.class)
    public ResponseEntity<LogbookErrorResponse> handleExportBusy(
            ExportBusyException ex, HttpServletRequest request) {
        ExportBusyWebSupport.clearProducibleMediaTypes(request);
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .contentType(MediaType.APPLICATION_JSON)
                .body(LogbookErrorResponse.of(LogbookErrorCode.EXPORT_BUSY, "Export capacity is in use", List.of()));
    }

    @ExceptionHandler(DataAccessException.class)
    public ResponseEntity<LogbookErrorResponse> handleDataAccess(
            DataAccessException ex, HttpServletRequest request, HttpServletResponse response) {
        SQLException sql = findSql(ex);
        String sqlState = sql == null ? null : sql.getSQLState();
        if ("57014".equals(sqlState) || ex instanceof org.springframework.dao.QueryTimeoutException) {
            if (response != null && response.isCommitted()) {
                throw ex;
            }
            if (response != null) {
                response.reset();
            }
            ExportBusyWebSupport.clearProducibleMediaTypes(request);
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(LogbookErrorResponse.of(LogbookErrorCode.QUERY_TIMEOUT, "Query timed out", List.of()));
        }
        String constraint = constraintName(sql);
        String message = sql == null || sql.getMessage() == null ? "" : sql.getMessage();
        if ("23505".equals(sqlState)) {
            if (contains(constraint, message, "uq_logbook_area_site_line_name")) {
                return conflict(LogbookErrorCode.AREA_NAME_CONFLICT, "Area name already exists");
            }
            if (contains(constraint, message, "uq_pending_correction_per_reading")) {
                return conflict(LogbookErrorCode.CORRECTION_ALREADY_PENDING, "Pending correction already exists");
            }
            if (contains(constraint, message, "logbook_operator_supervisor")) {
                return conflict(LogbookErrorCode.ASSIGNMENT_ALREADY_EXISTS, "Assignment already exists");
            }
            if (contains(constraint, message, "credential_id") || contains(constraint, message, "actor_webauthn")) {
                return conflict(LogbookErrorCode.WEBAUTHN_CREDENTIAL_EXISTS, "WebAuthn credential already registered");
            }
            return conflict(LogbookErrorCode.VALIDATION_FAILED, "Duplicate catalog record");
        }
        if ("23514".equals(sqlState)) {
            if (contains(constraint, message, "ck_logbook_parameter_bounds") || contains(constraint, message, "min_value")) {
                return ResponseEntity.unprocessableEntity()
                        .body(LogbookErrorResponse.of(LogbookErrorCode.PARAMETER_BOUNDS_INVALID, "Parameter bounds are invalid"));
            }
            if (contains(constraint, message, "discrepancy_delta")) {
                return ResponseEntity.unprocessableEntity()
                        .body(LogbookErrorResponse.of(LogbookErrorCode.DISCREPANCY_DELTA_INVALID, "discrepancy_delta is invalid"));
            }
            if (contains(constraint, message, "reviewed_by")) {
                return ResponseEntity.status(HttpStatus.FORBIDDEN)
                        .body(LogbookErrorResponse.of(
                                LogbookErrorCode.CORRECTION_SELF_APPROVAL_FORBIDDEN,
                                "Reviewer cannot approve or reject their own correction request"));
            }
            if (contains(constraint, message, "sign_count")) {
                return ResponseEntity.badRequest()
                        .body(LogbookErrorResponse.of(
                                LogbookErrorCode.WEBAUTHN_SIGN_COUNT_INVALID, "WebAuthn sign count is invalid"));
            }
        }
        if ("55000".equals(sqlState)) {
            return conflict(LogbookErrorCode.VALIDATION_FAILED, "Logbook reading is immutable");
        }
        throw ex;
    }

    private static ResponseEntity<LogbookErrorResponse> conflict(String code, String message) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(LogbookErrorResponse.of(code, message));
    }

    private static boolean contains(String constraint, String message, String needle) {
        return (constraint != null && constraint.toLowerCase().contains(needle.toLowerCase()))
                || (message != null && message.toLowerCase().contains(needle.toLowerCase()));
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
            Object constraint = server == null ? null : server.getClass().getMethod("getConstraint").invoke(server);
            return constraint == null ? null : constraint.toString();
        } catch (ReflectiveOperationException ignored) {
            return null;
        }
    }
}