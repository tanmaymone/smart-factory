package com.factory.central.batchai.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class GoldenBatchProfileDtos {

    private GoldenBatchProfileDtos() {}

    public record CreateGoldenBatchProfileRequest(
            @NotNull UUID recipeVersionId,
            @NotBlank @Size(max = 128) String name,
            @NotEmpty List<@NotNull UUID> sourceBatchIds,
            @Size(max = 2000) String notes,
            Boolean activate) {}

    public record GoldenBatchProfileResponse(
            UUID id,
            UUID recipeVersionId,
            String name,
            String notes,
            List<UUID> sourceBatchIds,
            GoldenEnvelopesDto envelopes,
            String approvedBy,
            Instant approvedAt,
            boolean active,
            String updatedBy,
            Instant updatedAt) {}

    public record GoldenEnvelopesDto(int schemaVersion, int sourceBatchCount, List<PhaseEnvelopeDto> phases) {}

    public record PhaseEnvelopeDto(
            UUID phaseId,
            String phaseCode,
            int sequenceOrder,
            QuantileBandDto durationSec,
            QuantileBandDto commandInterventionsTotal,
            Map<String, TagEnvelopeDto> tags) {}

    public record TagEnvelopeDto(
            String tagCode,
            String unit,
            QuantileBandDto value,
            QuantileBandDto valueMin,
            QuantileBandDto valueMax,
            QuantileBandDto d1,
            QuantileBandDto d2,
            QuantileBandDto peakAbsD1,
            QuantileBandDto peakAbsD2,
            QuantileBandDto timeAtTargetRatio,
            QuantileBandDto overshoot,
            QuantileBandDto commandInterventions) {}

    public record QuantileBandDto(
            int sampleCount, Double p10, Double p50, Double p90, Double mean, Double stdDev) {}
}