package com.factory.central.shiftreport;

import java.util.List;

public record ShiftReportErrorResponse(String code, String message, List<FieldErrorDetail> fieldErrors) {
    public record FieldErrorDetail(String field, String message) {}
}