package com.factory.central.ingestion.read;

import java.time.Instant;

public record QualityBucketRow(
        String tagCode,
        Instant bucketStart,
        Double numericValue,
        Double minValue,
        Double maxValue,
        Double avgValue,
        Boolean booleanValue,
        String stringValue,
        String quality,
        long sampleCount) {}