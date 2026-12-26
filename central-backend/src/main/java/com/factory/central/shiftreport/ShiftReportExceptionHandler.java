package com.factory.central.shiftreport;

import com.factory.central.exportgate.ExportBusyException;
import com.factory.central.exportgate.ExportBusyWebSupport;
import jakarta.servlet.http.HttpServletRequest;
import java.sql.SQLException;
import java.util.List;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice(basePackageClasses = ShiftReportController.class)
public class ShiftReportExceptionHandler {

    @ExceptionHandler(ShiftReportException.class)
    public ResponseEntity<ShiftReportErrorResponse> handle(ShiftReportException ex) {
        return ResponseEntity.status(ex.status())
                .body(new ShiftReportErrorResponse(ex.code(), ex.getMessage(), ex.fieldErrors()));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ShiftReportErrorResponse> handleValidation(MethodArgumentNotValidException ex) {
        var errors = ex.getBindingResult().getFieldErrors().stream()
                .map(fe -> new ShiftReportErrorResponse.FieldErrorDetail(fe.getField(), fe.getDefaultMessage()))
                .toList();
        return ResponseEntity.badRequest()
                .body(new ShiftReportErrorResponse(
                        ShiftReportErrorCode.VALIDATION_FAILED, "Validation failed", errors));
    }

    @ExceptionHandler(ExportBusyException.class)
    public ResponseEntity<ShiftReportErrorResponse> handleExportBusy(
            ExportBusyException ex, HttpServletRequest request) {
        ExportBusyWebSupport.clearProducibleMediaTypes(request);
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .contentType(MediaType.APPLICATION_JSON)
                .body(new ShiftReportErrorResponse(
                        ShiftReportErrorCode.EXPORT_BUSY, "Export capacity is in use", List.of()));
    }

    @ExceptionHandler(DataAccessException.class)
    public ResponseEntity<ShiftReportErrorResponse> handleDataAccess(
            DataAccessException ex, HttpServletRequest request) {
        if (isQueryTimeout(ex)) {
            ExportBusyWebSupport.clearProducibleMediaTypes(request);
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(new ShiftReportErrorResponse(
                            ShiftReportErrorCode.QUERY_TIMEOUT, "Query timed out", List.of()));
        }
        throw ex;
    }

    private static boolean isQueryTimeout(DataAccessException ex) {
        SQLException sql = findSql(ex);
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
}