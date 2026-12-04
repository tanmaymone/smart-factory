package com.factory.central.recipe.domain;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

public record RecipeRuleExecutionLog(
        UUID id,
        UUID batchRunId,
        UUID recipeRuleId,
        UUID phaseId,
        Instant triggeredAt,
        Map<String, Object> inputVector,
        RuleExecutionMode executionMode,
        RuleExecutionOutcome outcome,
        String detail,
        UUID commandId,
        UUID proposalId) {}