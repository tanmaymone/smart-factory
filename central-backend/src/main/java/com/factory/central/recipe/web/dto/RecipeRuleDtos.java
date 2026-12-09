package com.factory.central.recipe.web.dto;

import com.factory.central.recipe.domain.RuleExecutionMode;
import com.factory.central.recipe.rule.ast.RuleAction;
import com.factory.central.recipe.rule.ast.RuleCondition;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.util.UUID;

public final class RecipeRuleDtos {

    private RecipeRuleDtos() {}

    public record RecipeRuleRequest(
            UUID phaseId,
            @NotBlank @Size(max = 64) String ruleKey,
            @NotBlank @Size(max = 255) String name,
            @PositiveOrZero int priority,
            @NotNull RuleExecutionMode executionMode,
            @NotNull RuleCondition condition,
            @NotNull RuleAction action,
            @PositiveOrZero int dwellSeconds,
            @PositiveOrZero int cooldownSeconds,
            Double maxDeltaPerCommand,
            Integer maxAutoCommandsPerHour,
            Integer maxAutoCommandsPerBatch,
            @NotBlank @Size(max = 255) String ownerActorId,
            boolean enabled) {}

    public record RecipeRuleResponse(
            UUID id,
            UUID recipeVersionId,
            UUID phaseId,
            String phaseCode,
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
            boolean enabled,
            boolean priorApprovedWriteAvailable) {}
}