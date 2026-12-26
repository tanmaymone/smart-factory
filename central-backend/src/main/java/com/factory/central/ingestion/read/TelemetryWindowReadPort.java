package com.factory.central.ingestion.read;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.function.Consumer;

public interface TelemetryWindowReadPort {

    void streamGoodNumericSamples(
            String siteId,
            String lineId,
            Collection<String> tagCodes,
            Instant from,
            Instant to,
            boolean endInclusive,
            int queryTimeoutMs,
            long maxRows,
            Consumer<TelemetrySampleRow> consumer);

    BoundedTelemetryBatch readSamplesOrderedByTime(
            String siteId,
            String lineId,
            Collection<String> tagCodes,
            Instant from,
            Instant to,
            boolean endInclusive,
            int queryTimeoutMs,
            int maxSamples);

    List<QualityBucketRow> readQualityBuckets(
            String siteId,
            String lineId,
            Collection<String> tagCodes,
            Instant from,
            Instant to,
            String postgresInterval,
            TelemetryBucketAggregation aggregation,
            int queryTimeoutMs);

    record TelemetrySampleRow(String tagCode, Instant time, double numericValue) {}

    record RawTelemetrySampleRow(String tagCode, Instant time, Double numericValue, String quality) {}

    record BoundedTelemetryBatch(List<RawTelemetrySampleRow> rows, boolean truncated, long totalScanned) {}

    class TelemetryRowLimitExceededException extends RuntimeException {
        public TelemetryRowLimitExceededException(long maxRows) {
            super("telemetry stream exceeded max rows: " + maxRows);
        }
    }
}