package com.factory.central.hmi.domain;

import java.util.List;

public record HmiErrorResponse(String code, String message, List<FieldErrorDetail> fieldErrors) {

    public record FieldErrorDetail(String field, String message) {}

    public static HmiErrorResponse of(String code, String message) {
        return new HmiErrorResponse(code, message, List.of());
    }

    public static HmiErrorResponse of(String code, String message, List<FieldErrorDetail> fieldErrors) {
        return new HmiErrorResponse(code, message, fieldErrors == null ? List.of() : fieldErrors);
    }
}