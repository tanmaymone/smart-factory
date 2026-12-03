package com.factory.central.ingestion;

import java.time.Instant;

public record TelemetrySampleEvent(
        String siteId,
        String lineId,
        String tagCode,
        Object value,
        String quality,
        Instant sourceTimestamp,
        Instant ingestedAt) {}