package com.factory.central.batchai.persistence;

import com.factory.central.batchai.domain.PhaseSummaryStatus;
import java.time.Instant;
import java.util.UUID;

public record BatchPhaseSummaryRow(
        UUID id,
        UUID batchRunId,
        UUID recipeVersionId,
        UUID phaseId,
        String siteId,
        String lineId,
        String phaseCode,
        int sequenceOrder,
        PhaseSummaryStatus extractionStatus,
        Instant windowStart,
        Instant windowEnd,
        double durationSec,
        String telemetryStatsJson,
        String commandStatsJson,
        String logbookSnapshotJson,
        int logbookReadingCount,
        boolean logbookTruncated,
        Instant extractedAt,
        Instant finalizedAt) {}