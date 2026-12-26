package com.factory.central.recipe.web.dto;

import com.factory.central.recipe.domain.RecipeVersionStatus;
import com.factory.central.recipe.rule.ast.RuleAction;
import com.factory.central.recipe.rule.ast.RuleCondition;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class RecipeDtos {

    private RecipeDtos() {}

    public record RecipeCreateRequest(
            @NotBlank @Size(max = 64) String siteId,
            @NotBlank @Size(max = 64) String lineId,
            @NotBlank @Size(max = 64) String code,
            @NotBlank @Size(max = 255) String name,
            @Size(max = 4000) String description) {}

    public record RecipeUpdateRequest(
            @NotBlank @Size(max = 255) String name, @Size(max = 4000) String description) {}

    public record RecipeVersionCreateRequest(UUID cloneFromVersionId) {}

    public record RecipeVersionUpdateRequest(
            RuleCondition condition,
            RuleAction action,
            @PositiveOrZero Integer dwellSeconds,
            @PositiveOrZero Integer cooldownSeconds) {}

    public record LiveToggleRequest(@NotNull Boolean live) {}

    public record RecipeResponse(
            UUID id,
            String siteId,
            String lineId,
            String code,
            String name,
            String description,
            String ownerActorId,
            Instant createdAt,
            boolean live,
            UUID liveVersionId,
            long liveEpoch,
            String notLiveReason,
            String liveChangedBy,
            Instant liveChangedAt,
            List<RecipeVersionSummaryResponse> versions) {}

    public record RecipeVersionSummaryResponse(
            UUID id,
            UUID recipeId,
            int versionNumber,
            RecipeVersionStatus status,
            String configHash,
            String createdBy,
            Instant createdAt,
            String approvedBy,
            Instant approvedAt) {}

    public record RecipeVersionDetailResponse(
            UUID id,
            UUID recipeId,
            String siteId,
            String lineId,
            String recipeCode,
            int versionNumber,
            RecipeVersionStatus status,
            RuleCondition condition,
            RuleAction action,
            int dwellSeconds,
            int cooldownSeconds,
            String configHash,
            String createdBy,
            Instant createdAt,
            String approvedBy,
            Instant approvedAt,
            boolean live,
            UUID liveVersionId,
            long liveEpoch,
            String notLiveReason,
            List<SignalCompatibilityWarningDto> signalWarnings) {}

    public record SignalCompatibilityWarningDto(
            String code,
            String tagCode,
            double configuredDeadband,
            Double recommendedMaxDeadband,
            int windowSec,
            double minResolvableD1,
            double minResolvableD2,
            String message) {}

    public record LiveToggleResponse(
            UUID recipeId,
            boolean live,
            UUID liveVersionId,
            long liveEpoch,
            String notLiveReason,
            String liveChangedBy,
            Instant liveChangedAt) {}

    public record ExecutionLogItem(
            UUID id,
            UUID recipeId,
            UUID recipeVersionId,
            Instant triggeredAt,
            String outcome,
            String detail,
            long liveEpoch,
            UUID commandId,
            String commandStatus,
            String commandRejectionReason,
            Map<String, Object> inputVector) {}

    public record ExecutionLogPage(
            List<ExecutionLogItem> items, int page, int size, long totalElements, int totalPages) {}

    public record LiveSignalDto(
            String tagCode,
            String unit,
            String status,
            Double value,
            Double d1,
            Double d2,
            Double r2,
            int sampleCount,
            int windowSec,
            boolean valid,
            Instant lastSampleAt,
            String resetReason) {}

    public record LiveSignalsResponse(
            String siteId, String lineId, Instant capturedAt, List<LiveSignalDto> signals) {}
}
