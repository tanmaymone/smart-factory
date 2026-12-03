package com.factory.central.ingestion;

import java.time.Instant;
import java.util.Map;

/** Narrow read-only export of latest tag state + M4.4 staleness for logbook linkage. */
public interface LatestTelemetryReader {

    Map<TagScopeKey, LiveTagSnapshot> findLatestForScope(String siteId, String lineId);

    record TagScopeKey(String siteId, String lineId, String tagCode) {}

    record LiveTagSnapshot(
            String siteId,
            String lineId,
            String tagCode,
            Object value,
            Double numericValue,
            String quality,
            Instant timestamp,
            Long ageMs,
            boolean stale,
            String staleReason) {}
}