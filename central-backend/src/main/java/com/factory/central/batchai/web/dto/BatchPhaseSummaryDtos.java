package com.factory.central.batchai.web.dto;

import com.factory.central.batchai.domain.PhaseSummaryStatus;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class BatchPhaseSummaryDtos {

    private BatchPhaseSummaryDtos() {}

    public record BatchPhaseSummaryResponse(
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
            Map<String, TagPhaseTelemetryStatsDto> telemetryStats,
            PhaseCommandStatsDto commandStats,
            List<LogbookReadingSnapshotDto> logbookReadings,
            int logbookReadingCount,
            boolean logbookTruncated,
            Instant extractedAt,
            Instant finalizedAt) {}

    public record TagPhaseTelemetryStatsDto(
            String tagCode,
            String unit,
            long sampleCount,
            Double min,
            Double max,
            Double mean,
            Double firstValue,
            Double lastValue,
            Double targetValue,
            Double tolerance,
            Double timeAtTargetSec,
            Double timeAtTargetRatio,
            Double overshoot,
            Double peakAbsD1,
            Double peakAbsD2,
            Double meanD1,
            Double meanD2,
            long validDerivativeCount,
            Double meanR2) {}

    public record PhaseCommandStatsDto(
            int totalInterventions,
            int totalDispatched,
            int totalRejected,
            Map<String, TagCommandInterventionDto> byTag) {}

    public record TagCommandInterventionDto(
            String tagCode,
            int interventionCount,
            int dispatchedCount,
            int rejectedCount,
            int failedCount,
            Double netDelta,
            Double totalAbsDelta,
            int deltaSampleCount,
            Double firstAppliedValue,
            Double lastAppliedValue,
            Map<String, Integer> byOrigin) {}

    public record LogbookReadingSnapshotDto(
            UUID readingId,
            UUID equipmentId,
            String equipmentBusinessId,
            UUID parameterId,
            String parameterName,
            String unit,
            String linkedTagCode,
            String valueText,
            Double valueNumeric,
            Double minValue,
            Double maxValue,
            Boolean outOfRange,
            Instant recordedAt) {}
}