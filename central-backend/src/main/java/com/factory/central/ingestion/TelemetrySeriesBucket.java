package com.factory.central.ingestion;

import java.time.Instant;

public record TelemetrySeriesBucket(
        Instant time,
        int sampleCount,
        Double min,
        Double max,
        Double avg,
        Double stdDev,
        int badQualityCount) {}