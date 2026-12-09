package com.factory.central.recipe.web.dto;

import com.factory.central.recipe.domain.RuleExecutionMode;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import java.util.UUID;

public final class QuickRuleDtos {

    private QuickRuleDtos() {}

    public record QuickRuleCondition(
            @NotNull String comparator,
            @NotNull Double threshold,
            @PositiveOrZero int dwellSeconds) {}

    public record QuickRuleSafety(
            @PositiveOrZero Integer cooldownSeconds,
            String accelerationComparator,
            Double accelerationPerSecond2) {}

    public record QuickRuleRequest(
            @NotBlank String siteId,
            @NotBlank String lineId,
            @NotBlank String sensorTagCode,
            @NotNull @Valid QuickRuleCondition condition,
            @NotBlank String targetTagCode,
            @NotNull Double targetValue,
            @NotNull RuleExecutionMode startingMode,
            @Valid QuickRuleSafety safety) {}

    public record QuickRuleResponse(
            UUID recipeId,
            UUID recipeVersionId,
            String versionStatus,
            UUID phaseId,
            UUID ruleId,
            String ruleKey,
            RuleExecutionMode executionMode,
            boolean approvalRequired) {}
}