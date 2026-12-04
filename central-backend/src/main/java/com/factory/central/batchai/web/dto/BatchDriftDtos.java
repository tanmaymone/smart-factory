package com.factory.central.batchai.web.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class BatchDriftDtos {

    private BatchDriftDtos() {}

    public record BatchDriftSnapshotResponse(
            UUID batchRunId,
            String siteId,
            String lineId,
            UUID recipeVersionId,
            String batchStatus,
            UUID goldenProfileId,
            String goldenProfileName,
            UUID currentPhaseId,
            String currentPhaseCode,
            int currentPhaseSequenceOrder,
            double phaseElapsedSec,
            Double expectedDurationSec,
            Double phaseProgressRatio,
            MetricDriftDto durationDrift,
            String edgeHealthStatus,
            boolean edgeStale,
            boolean driftReliable,
            String suppressedReason,
            Instant evaluatedAt,
            List<TagDriftDto> tags) {}

    public record TagDriftDto(
            String tagCode,
            String unit,
            boolean activeInRegistry,
            String latestQuality,
            Long tagAgeMs,
            boolean stale,
            String staleReason,
            String signalStatus,
            boolean signalValid,
            int signalSampleCount,
            int signalMinSamplesRequired,
            Double signalR2,
            String signalResetReason,
            String driftStatus,
            String suppressedReason,
            MetricDriftDto value,
            MetricDriftDto d1,
            MetricDriftDto d2) {}

    public record MetricDriftDto(
            Double liveValue,
            Double p10,
            Double p50,
            Double p90,
            Double deltaFromMedian,
            Double zScore,
            Boolean outsideEnvelope,
            String varianceStatus) {}
}