package com.factory.central.recipe.service;

import com.factory.central.recipe.domain.RecipeErrorCode;
import com.factory.central.recipe.domain.RecipeErrorResponse;
import com.factory.central.recipe.domain.RecipeException;
import com.factory.central.recipe.rule.ast.ComparisonOperator;
import com.factory.central.recipe.rule.ast.GroupCondition;
import com.factory.central.recipe.rule.ast.PredicateCondition;
import com.factory.central.recipe.rule.ast.RuleAction;
import com.factory.central.recipe.rule.ast.RuleCondition;
import com.factory.central.recipe.rule.ast.SignalMetric;
import com.factory.central.recipe.web.dto.QuickRuleDtos.QuickRuleCondition;
import com.factory.central.recipe.web.dto.QuickRuleDtos.QuickRuleSafety;
import java.util.ArrayList;
import java.util.List;
import org.springframework.http.HttpStatus;

public final class QuickRuleAstBuilder {

    private QuickRuleAstBuilder() {}

    public static RuleCondition buildCondition(String sensorTagCode, QuickRuleCondition condition, QuickRuleSafety safety) {
        List<RuleCondition> predicates = new ArrayList<>();
        String comparator = condition.comparator().trim().toUpperCase();
        double threshold = condition.threshold();
        switch (comparator) {
            case "ABOVE" -> predicates.add(valuePredicate(sensorTagCode, ComparisonOperator.GT, threshold));
            case "BELOW" -> predicates.add(valuePredicate(sensorTagCode, ComparisonOperator.LT, threshold));
            case "RISING_FASTER_THAN" -> predicates.add(ratePredicate(sensorTagCode, ComparisonOperator.GT, threshold / 60.0));
            case "FALLING_FASTER_THAN" -> predicates.add(ratePredicate(sensorTagCode, ComparisonOperator.LT, -(threshold / 60.0)));
            default -> throw invalidAst("condition.comparator", "Unsupported comparator");
        }
        if (safety != null && safety.accelerationPerSecond2() != null) {
            if (safety.accelerationComparator() == null || safety.accelerationComparator().isBlank()) {
                throw invalidAst("safety.accelerationComparator", "Required when accelerationPerSecond2 is set");
            }
            ComparisonOperator op =
                    "ABOVE".equalsIgnoreCase(safety.accelerationComparator().trim()) ? ComparisonOperator.GT : ComparisonOperator.LT;
            predicates.add(new PredicateCondition(
                    "PREDICATE",
                    SignalMetric.D2,
                    sensorTagCode,
                    op,
                    safety.accelerationPerSecond2(),
                    null,
                    null,
                    null));
        }
        if (predicates.size() == 1) {
            return predicates.getFirst();
        }
        return new GroupCondition("ALL", predicates);
    }

    public static void validateCondition(QuickRuleCondition condition, QuickRuleSafety safety) {
        String comp = condition.comparator() == null ? "" : condition.comparator().trim().toUpperCase();
        if (comp.endsWith("FASTER_THAN")
                && (condition.threshold() == null || condition.threshold() <= 0)) {
            throw invalidAst("condition.threshold", "Must be positive for rate comparators");
        }
        if (safety != null && safety.accelerationPerSecond2() != null && (safety.accelerationComparator() == null || safety.accelerationComparator().isBlank())) {
            throw invalidAst("safety.accelerationComparator", "Required when accelerationPerSecond2 is set");
        }
    }

    public static RuleAction buildAction(String targetTagCode, double targetValue, int proposalTtlSeconds) {
        return new RuleAction(
                targetTagCode,
                com.factory.central.recipe.rule.ast.TargetCalculationMode.ABSOLUTE,
                targetValue,
                proposalTtlSeconds,
                "Quick rule write",
                null,
                null);
    }

    private static PredicateCondition valuePredicate(String tagCode, ComparisonOperator op, double threshold) {
        return new PredicateCondition("PREDICATE", SignalMetric.VALUE, tagCode, op, threshold, null, null, null);
    }

    private static PredicateCondition ratePredicate(String tagCode, ComparisonOperator op, double perSecond) {
        return new PredicateCondition("PREDICATE", SignalMetric.D1, tagCode, op, perSecond, null, null, null);
    }

    private static RecipeException invalidAst(String field, String message) {
        return new RecipeException(
                RecipeErrorCode.INVALID_RULE_AST,
                "Invalid rule AST",
                HttpStatus.UNPROCESSABLE_ENTITY,
                List.of(new RecipeErrorResponse.FieldErrorDetail(field, message)));
    }
}