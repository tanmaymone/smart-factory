package com.factory.central.recipe.domain;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

public record RecipeCommandProposal(
        UUID id,
        UUID batchRunId,
        UUID recipeRuleId,
        UUID phaseId,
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