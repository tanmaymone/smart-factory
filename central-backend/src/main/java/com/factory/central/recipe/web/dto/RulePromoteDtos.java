package com.factory.central.recipe.web.dto;

import com.factory.central.recipe.domain.RuleExecutionMode;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import java.util.List;
import java.util.UUID;

public final class RulePromoteDtos {

    private RulePromoteDtos() {}

    public record RulePromoteRequest(
            UUID backtestBatchRunId,
            boolean usePriorApprovedWrites,
            @NotNull @Positive Double maxDeltaPerCommand,
            @NotNull @Min(1) Integer maxAutoCommandsPerHour,
            @NotNull @Min(1) Integer maxAutoCommandsPerBatch,
            @PositiveOrZero Integer cooldownSeconds) {}

    public record RulePromoteResponse(
            UUID sourceVersionId,
            UUID draftVersionId,
            String draftStatus,
            UUID ruleId,
            String ruleKey,
            RuleExecutionMode executionMode,
            List<String> safetySummary) {}
}