package com.factory.central.batchai.domain;

import java.util.List;
import org.springframework.http.HttpStatus;

public class BatchAiException extends RuntimeException {

    private final String code;
    private final HttpStatus status;
    private final List<BatchAiErrorResponse.FieldErrorDetail> fieldErrors;

    public BatchAiException(String code, String message, HttpStatus status) {
        this(code, message, status, List.of());
    }

    public BatchAiException(
            String code,
            String message,
            HttpStatus status,
            List<BatchAiErrorResponse.FieldErrorDetail> fieldErrors) {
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

    public List<BatchAiErrorResponse.FieldErrorDetail> getFieldErrors() {
        return fieldErrors;
    }
}