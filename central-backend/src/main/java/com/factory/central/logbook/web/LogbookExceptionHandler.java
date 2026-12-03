package com.factory.central.logbook.web;

import com.factory.central.logbook.domain.LogbookErrorCode;
import com.factory.central.logbook.domain.LogbookErrorResponse;
import com.factory.central.logbook.domain.LogbookException;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartException;

@RestControllerAdvice(
        basePackageClasses = {
            LogbookEquipmentController.class,
            LogbookCatalogAdminController.class,
            LogbookFieldCredentialAdminController.class,
            LogbookFieldCredentialRegistrationController.class,
            LogbookFieldAuthController.class,
            LogbookReadingController.class,
            LogbookQrAdminController.class,
            LogbookMonitorController.class,
            LogbookExportAdminController.class,
            LogbookCorrectionController.class,
            LogbookCorrectionAdminController.class,
            LogbookAssignmentAdminController.class,
            LogbookAuditAdminController.class,
            LogbookShiftTimelineController.class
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
        if (path != null && path.contains("/api/logbook/readings") && !path.contains("/admin/")) {
            return ResponseEntity.status(HttpStatus.PAYLOAD_TOO_LARGE)
                    .body(LogbookErrorResponse.of(
                            LogbookErrorCode.EVIDENCE_FILE_TOO_LARGE,
                            "Evidence file exceeds maximum upload size"));
        }
        return ResponseEntity.status(HttpStatus.PAYLOAD_TOO_LARGE)
                .body(LogbookErrorResponse.of(
                        LogbookErrorCode.CATALOG_FILE_TOO_LARGE,
                        "Catalog file exceeds maximum upload size"));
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
                .body(LogbookErrorResponse.of(
                        LogbookErrorCode.VALIDATION_FAILED, "Request validation failed", fields));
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
                .body(LogbookErrorResponse.of(
                        LogbookErrorCode.VALIDATION_FAILED, "Malformed or unreadable request body"));
    }
}