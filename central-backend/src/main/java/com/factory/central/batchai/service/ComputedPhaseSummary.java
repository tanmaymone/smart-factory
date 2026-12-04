package com.factory.central.batchai.service;

import com.factory.central.batchai.domain.PhaseSummaryStatus;
import java.time.Instant;
import java.util.UUID;

record ComputedPhaseSummary(
        UUID batchRunId,
        UUID recipeVersionId,
        UUID phaseId,
        String siteId,
        String lineId,
        String phaseCode,
        int sequenceOrder,
        PhaseSummaryStatus status,
        Instant windowStart,
        Instant windowEnd,
        double durationSec,
        String telemetryJson,
        String commandJson,
        String logbookJson,
        int logbookReadingCount,
        boolean logbookTruncated) {}