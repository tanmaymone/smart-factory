package com.factory.central.recipe.web.dto;

import com.factory.central.recipe.domain.ProposalStatus;
import com.factory.central.recipe.domain.RuleExecutionMode;
import com.factory.central.recipe.domain.RuleExecutionOutcome;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class RuleExecutionDtos {

    private RuleExecutionDtos() {}

    public record RecipeCommandProposalResponse(
            UUID id,
            UUID batchRunId,
            UUID recipeRuleId,
            String ruleKey,
            UUID phaseId,
            String phaseCode,
            String siteId,
            String lineId,
            String tagCode,
            String proposedValue,
            String reason,
            Map<String, Object> triggerVector,
            ProposalStatus status,
            Instant createdAt,
            Instant expiresAt,
            UUID commandId,
            String reviewedBy,
            Instant reviewedAt,
            String reviewNote) {}

    public record ProposalRejectRequest(@NotBlank @Size(max = 500) String reviewNote) {}

    public record RecipeRuleExecutionLogResponse(
            UUID id,
            UUID batchRunId,
            UUID recipeRuleId,
            String ruleKey,
            UUID phaseId,
            Instant triggeredAt,
            Map<String, Object> inputVector,
            RuleExecutionMode executionMode,
            RuleExecutionOutcome outcome,
            String detail,
            UUID commandId,
            UUID proposalId,
            String commandStatus,
            String commandRejectionReason) {}

    public record RecipeRuleExecutionLogPageResponse(
            List<RecipeRuleExecutionLogResponse> items, int page, int size, long totalElements, int totalPages) {}
}