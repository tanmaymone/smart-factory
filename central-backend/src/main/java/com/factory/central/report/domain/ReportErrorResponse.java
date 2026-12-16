package com.factory.central.report.domain;

import java.util.List;

public record ReportErrorResponse(String code, String message, List<FieldErrorDetail> fieldErrors) {

    public record FieldErrorDetail(String field, String message) {}
}