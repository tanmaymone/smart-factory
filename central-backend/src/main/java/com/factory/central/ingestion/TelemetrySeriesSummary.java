package com.factory.central.ingestion;

import java.time.Instant;

public record TelemetrySeriesSummary(
        int sampleCount,
        Double min,
        Instant minAt,
        Double max,
        Instant maxAt,
        Double avg,
        Double stdDev,
        int badQualityCount) {}