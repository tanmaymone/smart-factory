package com.factory.central.hmi.web;

import com.factory.central.hmi.domain.HmiErrorCode;
import com.factory.central.hmi.domain.HmiErrorResponse;
import com.factory.central.hmi.domain.HmiException;
import java.sql.SQLException;
import java.util.List;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

@RestControllerAdvice(
        basePackageClasses = {
            HmiScreenController.class,
            HmiVersionController.class,
            HmiBackgroundController.class
        })
public class HmiExceptionHandler {

    @ExceptionHandler(HmiException.class)
    public ResponseEntity<HmiErrorResponse> handleHmi(HmiException ex) {
        return ResponseEntity.status(ex.getStatus())
                .body(HmiErrorResponse.of(ex.getCode(), ex.getMessage(), ex.getFieldErrors()));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<HmiErrorResponse> handleValidation(MethodArgumentNotValidException ex) {
        List<HmiErrorResponse.FieldErrorDetail> fields = ex.getBindingResult().getFieldErrors().stream()
                .map(err -> new HmiErrorResponse.FieldErrorDetail(err.getField(), err.getDefaultMessage()))
                .toList();
        return ResponseEntity.badRequest()
                .body(HmiErrorResponse.of(HmiErrorCode.VALIDATION_FAILED, "Request validation failed", fields));
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<HmiErrorResponse> handleMaxUpload(MaxUploadSizeExceededException ex) {
        return ResponseEntity.status(413)
                .body(HmiErrorResponse.of(HmiErrorCode.BACKGROUND_TOO_LARGE, "Background too large"));
    }

    @ExceptionHandler(DataAccessException.class)
    public ResponseEntity<HmiErrorResponse> handleDataAccess(DataAccessException ex) {
        if (isQueryTimeout(ex)) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .body(HmiErrorResponse.of(HmiErrorCode.QUERY_TIMEOUT, "Query timed out"));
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