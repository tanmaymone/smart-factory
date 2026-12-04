package com.factory.central.batchai.domain;

import java.util.List;

public record BatchAiErrorResponse(String code, String message, List<FieldErrorDetail> fieldErrors) {

    public record FieldErrorDetail(String field, String message) {}

    public static BatchAiErrorResponse of(String code, String message) {
        return new BatchAiErrorResponse(code, message, List.of());
    }

    public static BatchAiErrorResponse of(String code, String message, List<FieldErrorDetail> fieldErrors) {
        return new BatchAiErrorResponse(code, message, fieldErrors == null ? List.of() : List.copyOf(fieldErrors));
    }
}