package com.factory.central.report.service;

import com.factory.central.report.domain.ReportErrorCode;
import com.factory.central.report.domain.ReportException;
import com.factory.central.report.web.dto.ReportWebDtos.ReportScope;
import org.springframework.http.HttpStatus;

public final class ReportScopeParser {

    private ReportScopeParser() {}

    public static ReportScope parseRequestedScope(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new ReportException(
                    ReportErrorCode.VALIDATION_FAILED,
                    "Unsupported report scope",
                    HttpStatus.BAD_REQUEST);
        }
        return switch (raw.trim()) {
            case "REGISTERED_ONLY" -> ReportScope.REGISTERED_ONLY;
            case "MANUAL_ONLY", "COMBINED" -> throw new ReportException(
                    ReportErrorCode.SCOPE_MISMATCH,
                    "Only REGISTERED_ONLY report scope is supported",
                    HttpStatus.UNPROCESSABLE_ENTITY);
            default -> throw new ReportException(
                    ReportErrorCode.VALIDATION_FAILED,
                    "Unsupported report scope: " + raw,
                    HttpStatus.BAD_REQUEST);
        };
    }
}