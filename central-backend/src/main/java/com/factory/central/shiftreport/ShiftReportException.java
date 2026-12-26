package com.factory.central.shiftreport;

import java.util.List;
import org.springframework.http.HttpStatus;

public class ShiftReportException extends RuntimeException {

    private final String code;
    private final HttpStatus status;
    private final List<ShiftReportErrorResponse.FieldErrorDetail> fieldErrors;

    public ShiftReportException(String code, String message, HttpStatus status) {
        this(code, message, status, List.of());
    }

    public ShiftReportException(
            String code,
            String message,
            HttpStatus status,
            List<ShiftReportErrorResponse.FieldErrorDetail> fieldErrors) {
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

    public List<ShiftReportErrorResponse.FieldErrorDetail> fieldErrors() {
        return fieldErrors;
    }
}