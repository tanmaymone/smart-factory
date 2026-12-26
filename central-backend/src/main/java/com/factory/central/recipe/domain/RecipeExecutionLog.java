package com.factory.central.recipe.domain;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

public record RecipeExecutionLog(
        UUID id,
        UUID recipeId,
        UUID recipeVersionId,
        long liveEpoch,
        String siteId,
        String lineId,
        Instant triggeredAt,
        Map<String, Object> inputVector,
        RecipeExecutionOutcome outcome,
        String detail,
        UUID commandId) {}
