package com.factory.central.recipe.domain;

import java.util.List;
import org.springframework.http.HttpStatus;

public class RecipeException extends RuntimeException {

    private final String code;
    private final HttpStatus status;
    private final List<RecipeErrorResponse.FieldErrorDetail> fieldErrors;

    public RecipeException(String code, String message, HttpStatus status) {
        this(code, message, status, List.of());
    }

    public RecipeException(
            String code,
            String message,
            HttpStatus status,
            List<RecipeErrorResponse.FieldErrorDetail> fieldErrors) {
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

    public List<RecipeErrorResponse.FieldErrorDetail> getFieldErrors() {
        return fieldErrors;
    }
}