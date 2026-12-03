package com.factory.central.stream;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record BatchStreamEvent(
        String eventType,
        String siteId,
        String lineId,
        UUID batchRunId,
        Instant capturedAt,
        List<SignalSummary> signals) {

    public static final class EventType {
        public static final String SIGNAL_UPDATE = "SIGNAL_UPDATE";

        private EventType() {}
    }

    public record SignalSummary(
            String tagCode,
            String status,
            Double filteredValue,
            Double d1Value,
            Double d2Value,
            Double r2,
            int sampleCount,
            int windowSec,
            boolean valid,
            String resetReason) {}
}