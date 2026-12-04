package com.factory.central.batchai.domain;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;
import java.util.Map;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record BatchAiErrorResponse(
        String code, String message, List<FieldErrorDetail> fieldErrors, Map<String, Object> details) {

    public record FieldErrorDetail(String field, String message) {}

    public static BatchAiErrorResponse of(String code, String message) {
        return new BatchAiErrorResponse(code, message, List.of(), null);
    }

    public static BatchAiErrorResponse of(String code, String message, List<FieldErrorDetail> fieldErrors) {
        return new BatchAiErrorResponse(code, message, fieldErrors == null ? List.of() : List.copyOf(fieldErrors), null);
    }

    public static BatchAiErrorResponse of(
            String code, String message, List<FieldErrorDetail> fieldErrors, Map<String, Object> details) {
        return new BatchAiErrorResponse(
                code,
                message,
                fieldErrors == null ? List.of() : List.copyOf(fieldErrors),
                details == null || details.isEmpty() ? null : Map.copyOf(details));
    }
}