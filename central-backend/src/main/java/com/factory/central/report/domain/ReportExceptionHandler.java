package com.factory.central.report.domain;

import com.factory.central.exportgate.ExportBusyException;
import com.factory.central.exportgate.ExportBusyWebSupport;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.sql.SQLException;
import java.util.List;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

@RestControllerAdvice(basePackages = "com.factory.central.report.web")
public class ReportExceptionHandler {

    @ExceptionHandler(ReportException.class)
    public ResponseEntity<ReportErrorResponse> handle(ReportException ex) {
        return ResponseEntity.status(ex.status())
                .body(new ReportErrorResponse(ex.code(), ex.getMessage(), ex.fieldErrors()));
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<ReportErrorResponse> handleMaxUpload(MaxUploadSizeExceededException ex) {
        return ResponseEntity.status(HttpStatus.PAYLOAD_TOO_LARGE)
                .body(new ReportErrorResponse(ReportErrorCode.LOGO_TOO_LARGE, "Logo too large", java.util.List.of()));
    }

    @ExceptionHandler(ExportBusyException.class)
    public ResponseEntity<ReportErrorResponse> handleExportBusy(ExportBusyException ex, HttpServletRequest request) {
        ExportBusyWebSupport.clearProducibleMediaTypes(request);
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .contentType(MediaType.APPLICATION_JSON)
                .body(new ReportErrorResponse(ReportErrorCode.EXPORT_BUSY, "Export capacity is in use", List.of()));
    }

    @ExceptionHandler(DataAccessException.class)
    public ResponseEntity<ReportErrorResponse> handleDataAccess(
            DataAccessException ex, HttpServletRequest request, HttpServletResponse response) {
        if (!isQueryTimeout(ex)) {
            throw ex;
        }
        if (response != null && response.isCommitted()) {
            throw ex;
        }
        if (response != null) {
            response.reset();
        }
        ExportBusyWebSupport.clearProducibleMediaTypes(request);
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .contentType(MediaType.APPLICATION_JSON)
                .body(new ReportErrorResponse(ReportErrorCode.QUERY_TIMEOUT, "Query timed out", List.of()));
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