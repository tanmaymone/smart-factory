package com.factory.central.recipe.web.dto;

import com.factory.central.recipe.domain.RecipeVersionStatus;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class RecipeDtos {

    private RecipeDtos() {}

    public record CqaDto(
            @NotBlank @Size(max = 128) String metric,
            @Size(max = 32) String unit,
            Double targetMin,
            Double targetMax,
            @Size(max = 512) String notes) {}

    public record FailureModeDto(
            @NotBlank @Size(max = 64) String code,
            @NotBlank @Size(max = 255) String symptom,
            @Size(max = 1000) String likelyCause,
            @Size(max = 1000) String mitigation) {}

    public record TargetSetpointDto(
            @NotBlank @Size(max = 128) String tagCode,
            @NotNull Double targetValue,
            @PositiveOrZero Double tolerance,
            @Size(max = 32) String unit) {}

    public record RecipeCreateRequest(
            @NotBlank @Size(max = 64) String siteId,
            @NotBlank @Size(max = 64) String lineId,
            @NotBlank @Size(max = 64) String code,
            @NotBlank @Size(max = 255) String name,
            @Size(max = 4000) String description) {}

    public record RecipeUpdateRequest(
            @NotBlank @Size(max = 255) String name, @Size(max = 4000) String description) {}

    public record RecipeVersionSummaryResponse(
            UUID id,
            UUID recipeId,
            int versionNumber,
            RecipeVersionStatus status,
            String productFamily,
            String configHash,
            String createdBy,
            Instant createdAt,
            String approvedBy,
            Instant approvedAt) {}

    public record RecipeResponse(
            UUID id,
            String siteId,
            String lineId,
            String code,
            String name,
            String description,
            String ownerActorId,
            Instant createdAt,
            List<RecipeVersionSummaryResponse> versions) {}

    public record RecipeVersionCreateRequest(
            @Size(max = 128) String productFamily,
            @Size(max = 50) List<@Valid CqaDto> cqa,
            @Size(max = 50) List<@Valid FailureModeDto> failureModes,
            UUID cloneFromVersionId) {}

    public record RecipeVersionUpdateRequest(
            @Size(max = 128) String productFamily,
            @NotNull @Size(max = 50) List<@Valid CqaDto> cqa,
            @NotNull @Size(max = 50) List<@Valid FailureModeDto> failureModes) {}

    public record RecipePhaseRequest(
            @NotNull @Positive Integer sequenceOrder,
            @NotBlank @Size(max = 64) String phaseCode,
            @NotBlank @Size(max = 255) String name,
            @Size(max = 2000) String phaseObjective,
            @Size(max = 2000) String entryCriteria,
            @Size(max = 2000) String exitCriteria,
            @Positive Integer targetDurationSec,
            @Positive Integer maxDurationSec,
            @NotNull @Size(max = 50) List<@Valid TargetSetpointDto> targetSetpoints,
            @NotNull @Size(max = 50) List<@NotBlank @Size(max = 128) String> allowedManipulatedTags) {}

    public record RecipePhaseReplaceRequest(@NotNull @Size(max = 100) List<@Valid RecipePhaseRequest> phases) {}

    public record RecipePhaseResponse(
            UUID id,
            UUID recipeVersionId,
            int sequenceOrder,
            String phaseCode,
            String name,
            String phaseObjective,
            String entryCriteria,
            String exitCriteria,
            Integer targetDurationSec,
            Integer maxDurationSec,
            List<TargetSetpointDto> targetSetpoints,
            List<String> allowedManipulatedTags) {}

    public record SignalCompatibilityWarningDto(
            String code,
            String tagCode,
            double configuredDeadband,
            Double recommendedMaxDeadband,
            int windowSec,
            double minResolvableD1,
            double minResolvableD2,
            String message) {}

    public record RecipeVersionDetailResponse(
            UUID id,
            UUID recipeId,
            String siteId,
            String lineId,
            String recipeCode,
            int versionNumber,
            RecipeVersionStatus status,
            String productFamily,
            List<CqaDto> cqa,
            List<FailureModeDto> failureModes,
            String configHash,
            String createdBy,
            Instant createdAt,
            String approvedBy,
            Instant approvedAt,
            List<RecipePhaseResponse> phases,
            List<SignalCompatibilityWarningDto> signalWarnings,
            List<RecipeRuleDtos.RecipeRuleResponse> rules) {}
}