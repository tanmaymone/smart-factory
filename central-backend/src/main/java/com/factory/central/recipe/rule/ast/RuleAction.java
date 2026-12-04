package com.factory.central.recipe.rule.ast;

public record RuleAction(
        String targetTagCode,
        TargetCalculationMode calculationMode,
        Double value,
        Integer proposalTtlSeconds,
        String reasonTemplate,
        String alertSeverity,
        String alertMessage) {}