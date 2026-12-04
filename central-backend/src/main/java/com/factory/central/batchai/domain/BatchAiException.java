package com.factory.central.batchai.domain;

import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;

public class BatchAiException extends RuntimeException {

    private final String code;
    private final HttpStatus status;
    private final List<BatchAiErrorResponse.FieldErrorDetail> fieldErrors;
    private final Map<String, Object> details;

    public BatchAiException(String code, String message, HttpStatus status) {
        this(code, message, status, List.of(), null);
    }

    public BatchAiException(
            String code,
            String message,
            HttpStatus status,
            List<BatchAiErrorResponse.FieldErrorDetail> fieldErrors) {
        this(code, message, status, fieldErrors, null);
    }

    public BatchAiException(
            String code,
            String message,
            HttpStatus status,
            List<BatchAiErrorResponse.FieldErrorDetail> fieldErrors,
            Map<String, Object> details) {
        super(message);
        this.code = code;
        this.status = status;
        this.fieldErrors = fieldErrors == null ? List.of() : List.copyOf(fieldErrors);
        this.details = details == null || details.isEmpty() ? null : Map.copyOf(details);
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

    public Map<String, Object> getDetails() {
        return details;
    }
}