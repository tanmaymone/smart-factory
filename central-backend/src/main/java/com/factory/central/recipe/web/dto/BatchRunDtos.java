package com.factory.central.recipe.web.dto;

import com.factory.central.recipe.domain.BatchRunStatus;
import com.factory.central.recipe.domain.PhaseTransitionSource;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class BatchRunDtos {

    private BatchRunDtos() {}

    public record BatchCreateRequest(
            @NotBlank @Size(max = 64) String siteId,
            @NotBlank @Size(max = 64) String lineId,
            @NotNull UUID recipeVersionId,
            @NotBlank @Size(max = 128) String batchCode,
            boolean startImmediately,
            Map<String, Object> batchContext,
            @Size(max = 4000) String notes) {}

    public record BatchLifecycleNoteRequest(@Size(max = 4000) String notes) {}

    public record BatchCompleteRequest(@Size(max = 64) String outcomeGrade, @Size(max = 4000) String notes) {}

    public record BatchPhaseTransitionRequest(@NotNull UUID toPhaseId) {}

    public record BatchPhaseSummaryDto(UUID id, int sequenceOrder, String phaseCode, String name) {}

    public record BatchRunResponse(
            UUID id,
            String siteId,
            String lineId,
            UUID recipeVersionId,
            String recipeCode,
            int recipeVersionNumber,
            String batchCode,
            BatchRunStatus status,
            UUID currentPhaseId,
            BatchPhaseSummaryDto currentPhase,
            boolean autoCommandEnabled,
            Map<String, Object> batchContext,
            String createdBy,
            Instant createdAt,
            String startedBy,
            Instant startedAt,
            Instant endedAt,
            String outcomeGrade,
            String notes) {}

    public record BatchRunPageResponse(
            List<BatchRunResponse> items, int page, int size, long totalElements, int totalPages) {}

    public record BatchPhaseHistoryResponse(
            UUID id,
            UUID batchRunId,
            UUID fromPhaseId,
            String fromPhaseCode,
            UUID toPhaseId,
            String toPhaseCode,
            PhaseTransitionSource transitionSource,
            String actorOrRuleId,
            Instant transitionedAt) {}
}