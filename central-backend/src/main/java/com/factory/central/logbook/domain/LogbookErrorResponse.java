package com.factory.central.logbook.domain;

import java.util.List;

public record LogbookErrorResponse(String code, String message, List<FieldErrorDetail> fieldErrors) {

    public record FieldErrorDetail(String field, String message) {}

    public static LogbookErrorResponse of(String code, String message) {
        return new LogbookErrorResponse(code, message, List.of());
    }

    public static LogbookErrorResponse of(String code, String message, List<FieldErrorDetail> fieldErrors) {
        return new LogbookErrorResponse(code, message, fieldErrors == null ? List.of() : List.copyOf(fieldErrors));
    }
}