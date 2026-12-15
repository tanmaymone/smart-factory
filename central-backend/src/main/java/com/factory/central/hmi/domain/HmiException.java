package com.factory.central.hmi.domain;

import java.util.List;
import org.springframework.http.HttpStatus;

public class HmiException extends RuntimeException {

    private final String code;
    private final HttpStatus status;
    private final List<HmiErrorResponse.FieldErrorDetail> fieldErrors;

    public HmiException(String code, String message, HttpStatus status) {
        this(code, message, status, List.of());
    }

    public HmiException(
            String code,
            String message,
            HttpStatus status,
            List<HmiErrorResponse.FieldErrorDetail> fieldErrors) {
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

    public List<HmiErrorResponse.FieldErrorDetail> getFieldErrors() {
        return fieldErrors;
    }
}