package com.factory.central.recipe.domain;

import java.util.List;

public record RecipeErrorResponse(String code, String message, List<FieldErrorDetail> fieldErrors) {

    public record FieldErrorDetail(String field, String message) {}

    public static RecipeErrorResponse of(String code, String message) {
        return new RecipeErrorResponse(code, message, List.of());
    }

    public static RecipeErrorResponse of(String code, String message, List<FieldErrorDetail> fieldErrors) {
        return new RecipeErrorResponse(code, message, fieldErrors == null ? List.of() : List.copyOf(fieldErrors));
    }
}