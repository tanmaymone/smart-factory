package com.factory.central.ingestion.read;

import java.time.Instant;
import java.util.Collection;
import java.util.Map;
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

    record TelemetrySampleRow(String tagCode, Instant time, double numericValue) {}

    class TelemetryRowLimitExceededException extends RuntimeException {
        public TelemetryRowLimitExceededException(long maxRows) {
            super("telemetry stream exceeded max rows: " + maxRows);
        }
    }
}