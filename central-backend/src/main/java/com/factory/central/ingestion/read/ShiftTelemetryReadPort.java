package com.factory.central.ingestion.read;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

public interface ShiftTelemetryReadPort {

    WindowTagSummary summarizeWindow(String siteId, String lineId, Instant from, Instant toExclusive, int maxTags);

    List<NearestGoodSample> findNearestGoodNumericSamples(
            String siteId, String lineId, List<TagTimestampKey> lookups, Duration maxPriorLookback);

    List<ShiftTelemetryAlarmRow> readLiveAlarmSnapshot(String siteId, String lineId);

    record TagTimestampKey(String tagCode, Instant recordedAt) {}

    record TagWindowStats(
            String tagCode,
            long sampleCount,
            Double min,
            Double max,
            Double avg,
            long badQualityCount) {}

    record WindowTagSummary(List<TagWindowStats> tags, long totalBadQualityCount, boolean truncated) {}

    record NearestGoodSample(String tagCode, Instant recordedAt, double numericValue, Instant sampleTime) {}

    record ShiftTelemetryAlarmRow(
            String tagCode,
            Double numericValue,
            boolean alarmFrozen,
            Instant sampleTimestamp,
            Instant observedAt) {}
}