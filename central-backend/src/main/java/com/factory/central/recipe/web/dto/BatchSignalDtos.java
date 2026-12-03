package com.factory.central.recipe.web.dto;

import com.factory.central.recipe.domain.BatchRunStatus;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class BatchSignalDtos {

    private BatchSignalDtos() {}

    public record TagLiveSignalDto(
            String tagCode,
            String unit,
            String mode,
            String status,
            Double filteredValue,
            Double d1Value,
            Double d2Value,
            Double r2,
            int sampleCount,
            int minSamplesRequired,
            int windowSec,
            boolean valid,
            Instant lastSampleAt,
            String resetReason,
            Instant lastReplayAt,
            long replayCount) {}

    public record BatchLiveSignalsResponse(
            UUID batchRunId,
            String siteId,
            String lineId,
            UUID recipeVersionId,
            String batchCode,
            BatchRunStatus batchStatus,
            UUID currentPhaseId,
            boolean liveTrackingActive,
            String edgeHealthStatus,
            int windowSec,
            Instant evaluatedAt,
            List<TagLiveSignalDto> signals) {}
}