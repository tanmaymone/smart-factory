package com.factory.central.logbook.domain;

import java.util.List;
import org.springframework.http.HttpStatus;

public class LogbookException extends RuntimeException {

    private final String code;
    private final HttpStatus status;
    private final List<LogbookErrorResponse.FieldErrorDetail> fieldErrors;

    public LogbookException(String code, String message, HttpStatus status) {
        this(code, message, status, List.of());
    }

    public LogbookException(
            String code,
            String message,
            HttpStatus status,
            List<LogbookErrorResponse.FieldErrorDetail> fieldErrors) {
        super(message);
        this.code = code;
        this.status = status;
        this.fieldErrors = fieldErrors == null ? List.of() : List.copyOf(fieldErrors);
    }

    public String getCode() {
        return code;
    }

    public HttpStatus getStatus() {
        return status;
    }

    public List<LogbookErrorResponse.FieldErrorDetail> getFieldErrors() {
        return fieldErrors;
    }
}