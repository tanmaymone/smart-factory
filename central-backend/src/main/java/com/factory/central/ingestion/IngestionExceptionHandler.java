package com.factory.central.ingestion;

import com.factory.central.exportgate.ExportBusyException;
import com.factory.central.exportgate.ExportBusyWebSupport;
import jakarta.servlet.http.HttpServletRequest;
import java.sql.SQLException;
import java.util.List;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice(basePackageClasses = TelemetryController.class)
public class IngestionExceptionHandler {

    @ExceptionHandler(IngestionException.class)
    public ResponseEntity<IngestionErrorResponse> handleIngestion(IngestionException ex) {
        return ResponseEntity.status(ex.getStatus())
                .body(IngestionErrorResponse.of(ex.getCode(), ex.getMessage(), ex.getFieldErrors()));
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<IngestionErrorResponse> handleUnreadable(HttpMessageNotReadableException ex) {
        return ResponseEntity.badRequest()
                .body(IngestionErrorResponse.of(
                        IngestionErrorCode.VALIDATION_FAILED, "Malformed or unreadable request body"));
    }

    @ExceptionHandler(ExportBusyException.class)
    public ResponseEntity<IngestionErrorResponse> handleExportBusy(
            ExportBusyException ex, HttpServletRequest request) {
        ExportBusyWebSupport.clearProducibleMediaTypes(request);
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .contentType(MediaType.APPLICATION_JSON)
                .body(IngestionErrorResponse.of(
                        IngestionErrorCode.EXPORT_BUSY, "Export capacity is in use", List.of()));
    }

    @ExceptionHandler(DataAccessException.class)
    public ResponseEntity<IngestionErrorResponse> handleDataAccess(
            DataAccessException ex, HttpServletRequest request) {
        if (isQueryTimeout(ex)) {
            ExportBusyWebSupport.clearProducibleMediaTypes(request);
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(IngestionErrorResponse.of(
                            IngestionErrorCode.QUERY_TIMEOUT, "Query timed out", List.of()));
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
