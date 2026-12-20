package com.factory.central.command;

import java.time.Instant;
import java.util.UUID;

public record CommandAuditResponse(
        UUID commandId,
        String siteId,
        String lineId,
        String tagCode,
        String requestedValue,
        String previousValue,
        String requestedBy,
        String reason,
        String status,
        String rejectionReason,
        String appliedValue,
        Instant createdAt,
        Instant ackedAt,
        String originType,
        UUID batchRunId,
        UUID recipeRuleId,
        UUID proposalId,
        UUID aiSuggestionId,
        UUID recipeId,
        UUID recipeVersionId) {

    static CommandAuditResponse from(CommandAuditLog log) {
        return new CommandAuditResponse(
                log.getCommandId(),
                log.getSiteId(),
                log.getLineId(),
                log.getTagCode(),
                log.getRequestedValue(),
                log.getPreviousValue(),
                log.getRequestedBy(),
                log.getReason(),
                log.getStatus().asString(),
                log.getRejectionReason(),
                log.getAppliedValue(),
                log.getCreatedAt(),
                log.getAckedAt(),
                log.getOriginType() == null ? CommandOriginType.OPERATOR.asString() : log.getOriginType().asString(),
                log.getBatchRunId(),
                log.getRecipeRuleId(),
                log.getProposalId(),
                log.getAiSuggestionId(),
                log.getRecipeId(),
                log.getRecipeVersionId());
    }
}
