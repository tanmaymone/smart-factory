package com.factory.central.recipe.signal;

import java.time.Instant;
import java.util.UUID;

public record BatchSignalMetricRow(
        UUID id,
        UUID batchRunId,
        String siteId,
        String lineId,
        String tagCode,
        Instant capturedAt,
        Double filteredValue,
        Double d1Value,
        Double d2Value,
        Double r2,
        int sampleCount,
        int windowSec,
        boolean valid) {}