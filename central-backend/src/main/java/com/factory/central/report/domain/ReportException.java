package com.factory.central.report.domain;

import java.util.List;
import org.springframework.http.HttpStatus;

public class ReportException extends RuntimeException {

    private final String code;
    private final HttpStatus status;
    private final List<ReportErrorResponse.FieldErrorDetail> fieldErrors;

    public ReportException(String code, String message, HttpStatus status) {
        this(code, message, status, List.of());
    }

    public ReportException(
            String code, String message, HttpStatus status, List<ReportErrorResponse.FieldErrorDetail> fieldErrors) {
        super(message);
        this.code = code;
        this.status = status;
        this.fieldErrors = fieldErrors == null ? List.of() : List.copyOf(fieldErrors);
    }

    public String code() {
        return code;
    }

    public HttpStatus status() {
        return status;
    }

    public List<ReportErrorResponse.FieldErrorDetail> fieldErrors() {
        return fieldErrors;
    }
}