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

    public ValidatedScope validateForShiftTimeline(String siteId, String lineId, Instant from, Instant to) {
        LogbookProperties.Timeline timeline = properties.getTimeline();
        String normalizedSite = requireNonBlank(siteId, "siteId");
        String normalizedLine = blankToNull(lineId);
        if (normalizedLine != null) {
            scopeLookup
                    .findLine(normalizedSite, normalizedLine)
                    .orElseThrow(() -> new LogbookException(
                            LogbookErrorCode.LINE_NOT_FOUND,
                            "Line not found: " + normalizedSite + "/" + normalizedLine,
                            HttpStatus.NOT_FOUND));
        } else {
            scopeLookup
                    .findSite(normalizedSite)
                    .orElseThrow(() -> new LogbookException(
                            LogbookErrorCode.SITE_NOT_FOUND,
                            "Site not found: " + normalizedSite,
                            HttpStatus.NOT_FOUND));
        }
        return validateWindowOnly(normalizedSite, normalizedLine, from, to, timeline.getDefaultWindowHours(), timeline.getMaxWindowDays());
    }

    public void validateShiftPagination(int page, int size) {
        LogbookProperties.Timeline timeline = properties.getTimeline();
        if (page < 0) {
            throw invalidParam("page", "page must be >= 0");
        }
        int maxSize = timeline.getMaxPageSize();
        if (size < 1 || size > maxSize) {
            throw invalidParam("size", "size must be between 1 and " + maxSize);
        }
        long depth = (long) (page + 1) * size;
        if (depth > timeline.getMaxMergeDepth()) {
            throw invalidParam("size", "(page + 1) * size must not exceed " + timeline.getMaxMergeDepth());
        }
    }

    public int normalizeShiftPageSize(Integer size) {
        int requested = size == null ? properties.getTimeline().getDefaultPageSize() : size;
        validateShiftPagination(0, requested);
        return requested;
    }

    private ValidatedScope validateWindowOnly(
            String siteId, String lineId, Instant from, Instant to, int defaultWindowHours, int maxWindowDays) {
        Instant resolvedTo = to != null ? to : clock.instant();
        Instant resolvedFrom = from != null ? from : resolvedTo.minus(Duration.ofHours(defaultWindowHours));
        if (resolvedFrom.isAfter(resolvedTo)) {
            throw invalidParam("from", "from must not be after to");
        }
        Duration span = Duration.between(resolvedFrom, resolvedTo);
        if (span.compareTo(Duration.ofDays(maxWindowDays)) > 0) {
            throw invalidParam("from", "time window must not exceed " + maxWindowDays + " days");
        }
        return new ValidatedScope(siteId, lineId, resolvedFrom, resolvedTo);
    }

    private static LogbookException invalidParam(String field, String message) {
        return new LogbookException(
                LogbookErrorCode.INVALID_PARAMETER,
                "Invalid value for parameter '" + field + "'",
                HttpStatus.BAD_REQUEST,
                List.of(new LogbookErrorResponse.FieldErrorDetail(field, message)));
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