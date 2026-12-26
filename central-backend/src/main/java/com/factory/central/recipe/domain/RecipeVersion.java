package com.factory.central.recipe.domain;

import com.factory.central.recipe.rule.ast.RuleAction;
import com.factory.central.recipe.rule.ast.RuleCondition;
import java.time.Instant;
import java.util.UUID;

public record RecipeVersion(
        UUID id,
        UUID recipeId,
        int versionNumber,
        RecipeVersionStatus status,
        RuleCondition condition,
        RuleAction action,
        int dwellSeconds,
        int cooldownSeconds,
        Double maxDeltaPerCommand,
        String configHash,
        String createdBy,
        Instant createdAt,
        String approvedBy,
        Instant approvedAt) {}
