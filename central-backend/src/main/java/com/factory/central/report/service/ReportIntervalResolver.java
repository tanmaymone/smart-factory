package com.factory.central.report.service;

import com.factory.central.report.domain.ReportErrorCode;
import com.factory.central.report.domain.ReportException;
import com.factory.central.report.service.ReportWindowNormalizer.NormalizedWindow;
import com.factory.central.report.web.dto.ReportWebDtos.ReportScope;
import java.time.Duration;
import java.time.temporal.ChronoUnit;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

@Component
public class ReportIntervalResolver {

    private static final String[] WHITELIST = {"1m", "5m", "15m", "30m", "1h", "2h", "4h", "8h", "1d"};

    public record ResolvedInterval(String token, long intervalMicros, int bucketCount, String postgresInterval) {}

    public ResolvedInterval resolve(
            ReportScope scope, String requestedInterval, String configDefault, NormalizedWindow window) {
        if (scope == ReportScope.MANUAL_ONLY) {
            return new ResolvedInterval("EXACT_EVENTS", 0, 0, null);
        }
        String token = normalizeToken(requestedInterval, configDefault);
        if ("EXACT_EVENTS".equals(token)) {
            throw invalidInterval();
        }
        long intervalMicros;
        if ("AUTO".equals(token)) {
            token = pickAuto(window);
            intervalMicros = microsFor(token);
        } else {
            intervalMicros = microsFor(token);
        }
        long windowMicros = ChronoUnit.MICROS.between(window.from(), window.to());
        int buckets = Math.toIntExact(Math.ceilDiv(windowMicros, intervalMicros));
        if (buckets > 1000) {
            throw new ReportException(
                    ReportErrorCode.BUCKET_CAP_EXCEEDED, "Too many buckets", HttpStatus.UNPROCESSABLE_ENTITY);
        }
        return new ResolvedInterval(token, intervalMicros, buckets, toPostgresInterval(token));
    }

    private static String normalizeToken(String requested, String configDefault) {
        String token = requested == null || requested.isBlank() ? configDefault : requested.trim();
        if (token == null || token.isBlank()) {
            return "AUTO";
        }
        return token;
    }

    private static String pickAuto(NormalizedWindow window) {
        long hours = Duration.between(window.from(), window.to()).toHours();
        if (hours <= 4) {
            return "1m";
        }
        if (hours <= 20) {
            return "5m";
        }
        if (hours <= 60) {
            return "15m";
        }
        if (hours <= 5 * 24) {
            return "30m";
        }
        if (hours <= 10 * 24) {
            return "1h";
        }
        if (hours <= 20 * 24) {
            return "2h";
        }
        if (hours <= 40 * 24) {
            return "4h";
        }
        if (hours <= 80 * 24) {
            return "8h";
        }
        return "1d";
    }

    private static long microsFor(String token) {
        if ("AUTO".equals(token) || "EXACT_EVENTS".equals(token)) {
            throw invalidInterval();
        }
        for (String step : WHITELIST) {
            if (step.equals(token)) {
                return switch (token) {
                    case "1m" -> Duration.ofMinutes(1).toNanos() / 1000;
                    case "5m" -> Duration.ofMinutes(5).toNanos() / 1000;
                    case "15m" -> Duration.ofMinutes(15).toNanos() / 1000;
                    case "30m" -> Duration.ofMinutes(30).toNanos() / 1000;
                    case "1h" -> Duration.ofHours(1).toNanos() / 1000;
                    case "2h" -> Duration.ofHours(2).toNanos() / 1000;
                    case "4h" -> Duration.ofHours(4).toNanos() / 1000;
                    case "8h" -> Duration.ofHours(8).toNanos() / 1000;
                    case "1d" -> Duration.ofDays(1).toNanos() / 1000;
                    default -> throw invalidInterval();
                };
            }
        }
        throw invalidInterval();
    }

    private static String toPostgresInterval(String token) {
        return switch (token) {
            case "1m" -> "1 minute";
            case "5m" -> "5 minutes";
            case "15m" -> "15 minutes";
            case "30m" -> "30 minutes";
            case "1h" -> "1 hour";
            case "2h" -> "2 hours";
            case "4h" -> "4 hours";
            case "8h" -> "8 hours";
            case "1d" -> "1 day";
            default -> throw invalidInterval();
        };
    }

    private static ReportException invalidInterval() {
        return new ReportException(ReportErrorCode.INTERVAL_INVALID, "Invalid interval", HttpStatus.UNPROCESSABLE_ENTITY);
    }
}