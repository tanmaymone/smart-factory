package com.factory.central.recipe.rule.ast;

public record PredicateCondition(
        String type,
        SignalMetric metric,
        String tagCode,
        ComparisonOperator operator,
        Double threshold,
        Double low,
        Double high,
        Double minR2)
        implements RuleCondition {}