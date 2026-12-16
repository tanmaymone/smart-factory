package com.factory.central.report.service;

import com.factory.central.report.ReportProperties;
import com.factory.central.report.domain.ReportErrorCode;
import com.factory.central.report.domain.ReportException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

@Component
public class ReportWindowNormalizer {

    private final ReportProperties properties;
    private final Clock clock;

    public ReportWindowNormalizer(ReportProperties properties, Clock clock) {
        this.properties = properties;
        this.clock = clock;
    }

    public record NormalizedWindow(Instant from, Instant to) {}

    public NormalizedWindow normalize(Instant from, Instant to) {
        Instant resolvedTo = to != null ? to.truncatedTo(ChronoUnit.MICROS) : clock.instant().truncatedTo(ChronoUnit.MICROS);
        Instant resolvedFrom = from != null
                ? from.truncatedTo(ChronoUnit.MICROS)
                : resolvedTo.minus(Duration.ofHours(properties.getDefaultWindowHours()));
        if (!resolvedFrom.isBefore(resolvedTo)) {
            throw new ReportException(ReportErrorCode.RANGE_INVALID, "Invalid time range", HttpStatus.UNPROCESSABLE_ENTITY);
        }
        if (Duration.between(resolvedFrom, resolvedTo).compareTo(Duration.ofDays(properties.getMaxWindowDays())) > 0) {
            throw new ReportException(ReportErrorCode.RANGE_TOO_WIDE, "Time window too wide", HttpStatus.UNPROCESSABLE_ENTITY);
        }
        return new NormalizedWindow(resolvedFrom, resolvedTo);
    }
}