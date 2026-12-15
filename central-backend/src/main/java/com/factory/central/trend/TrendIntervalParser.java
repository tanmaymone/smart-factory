package com.factory.central.trend;

import java.util.Locale;
import java.util.Map;

public final class TrendIntervalParser {

    private static final Map<String, TrendInterval> BY_TOKEN = Map.of(
            "1m", new TrendInterval("1m", java.time.Duration.ofMinutes(1), "1 minute"),
            "5m", new TrendInterval("5m", java.time.Duration.ofMinutes(5), "5 minutes"),
            "15m", new TrendInterval("15m", java.time.Duration.ofMinutes(15), "15 minutes"),
            "1h", new TrendInterval("1h", java.time.Duration.ofHours(1), "1 hour"),
            "6h", new TrendInterval("6h", java.time.Duration.ofHours(6), "6 hours"),
            "1d", new TrendInterval("1d", java.time.Duration.ofDays(1), "1 day"));

    private TrendIntervalParser() {}

    public static TrendInterval parseRequired(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new TrendIntervalException("interval is required");
        }
        TrendInterval interval = BY_TOKEN.get(raw.trim().toLowerCase(Locale.ROOT));
        if (interval == null) {
            throw new TrendIntervalException(
                    "interval must be one of: 1m, 5m, 15m, 1h, 6h, 1d");
        }
        return interval;
    }
}