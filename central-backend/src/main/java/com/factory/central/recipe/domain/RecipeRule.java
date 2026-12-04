package com.factory.central.recipe.domain;

import com.factory.central.recipe.rule.ast.RuleAction;
import com.factory.central.recipe.rule.ast.RuleCondition;
import java.util.UUID;

public record RecipeRule(
        UUID id,
        UUID recipeVersionId,
        UUID phaseId,
        String ruleKey,
        String name,
        int priority,
        RuleExecutionMode executionMode,
        RuleCondition condition,
        RuleAction action,
        int dwellSeconds,
        int cooldownSeconds,
        Double maxDeltaPerCommand,
        Integer maxAutoCommandsPerHour,
        Integer maxAutoCommandsPerBatch,
        String ownerActorId,
        boolean enabled) {}