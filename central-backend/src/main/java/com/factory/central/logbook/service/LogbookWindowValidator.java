package com.factory.central.logbook.service;

import com.factory.central.logbook.LogbookProperties;
import com.factory.central.logbook.domain.LogbookErrorCode;
import com.factory.central.logbook.domain.LogbookErrorResponse;
import com.factory.central.logbook.domain.LogbookException;
import com.factory.central.logbook.web.dto.LogbookMonitorDtos.ValidatedScope;
import com.factory.central.registry.RegistryScopeLookup;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

@Component
public class LogbookWindowValidator {

    private final RegistryScopeLookup scopeLookup;
    private final LogbookProperties properties;
    private final Clock clock;

    public LogbookWindowValidator(RegistryScopeLookup scopeLookup, LogbookProperties properties, Clock clock) {
        this.scopeLookup = scopeLookup;
        this.properties = properties;
        this.clock = clock;
    }

    public ValidatedScope validateForMonitor(String siteId, String lineId, Instant from, Instant to) {
        LogbookProperties.Monitor monitor = properties.getMonitor();
        return validate(siteId, lineId, from, to, monitor.getDefaultWindowHours(), monitor.getMaxWindowDays());
    }

    public ValidatedScope validateForExport(String siteId, String lineId, Instant from, Instant to) {
        LogbookProperties.Export export = properties.getExport();
        return validate(siteId, lineId, from, to, export.getDefaultWindowHours(), export.getMaxWindowDays());
    }

    private ValidatedScope validate(
            String siteId, String lineId, Instant from, Instant to, int defaultWindowHours, int maxWindowDays) {
        String normalizedSite = requireNonBlank(siteId, "siteId");
        String normalizedLine = blankToNull(lineId);
        if (normalizedLine != null) {
            scopeLookup
                    .findLine(normalizedSite, normalizedLine)
                    .orElseThrow(() -> new LogbookException(
                            LogbookErrorCode.LINE_NOT_FOUND,
                            "Line not found: " + normalizedSite + "/" + normalizedLine,
                            HttpStatus.NOT_FOUND));
        }
        Instant resolvedTo = to != null ? to : clock.instant();
        Instant resolvedFrom = from != null ? from : resolvedTo.minus(Duration.ofHours(defaultWindowHours));
        if (resolvedFrom.isAfter(resolvedTo)) {
            throw new LogbookException(
                    LogbookErrorCode.INVALID_PARAMETER,
                    "Invalid value for parameter 'from'",
                    HttpStatus.BAD_REQUEST,
                    List.of(new LogbookErrorResponse.FieldErrorDetail("from", "from must not be after to")));
        }
        long maxSpanDays = maxWindowDays;
        Duration span = Duration.between(resolvedFrom, resolvedTo);
        if (span.compareTo(Duration.ofDays(maxSpanDays)) > 0) {
            throw new LogbookException(
                    LogbookErrorCode.INVALID_PARAMETER,
                    "Invalid value for parameter 'from'",
                    HttpStatus.BAD_REQUEST,
                    List.of(new LogbookErrorResponse.FieldErrorDetail(
                            "from", "time window must not exceed " + maxSpanDays + " days")));
        }
        return new ValidatedScope(normalizedSite, normalizedLine, resolvedFrom, resolvedTo);
    }

    private static String requireNonBlank(String value, String field) {
        if (value == null || value.isBlank()) {
            throw new LogbookException(
                    LogbookErrorCode.VALIDATION_FAILED,
                    "Request validation failed",
                    HttpStatus.BAD_REQUEST,
                    List.of(new LogbookErrorResponse.FieldErrorDetail(field, "must not be blank")));
        }
        return value.trim();
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}