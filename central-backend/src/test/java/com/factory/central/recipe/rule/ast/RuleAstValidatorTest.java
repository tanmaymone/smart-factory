package com.factory.central.recipe.rule.ast;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.factory.central.recipe.RecipeProperties;
import com.factory.central.recipe.domain.RecipeErrorCode;
import com.factory.central.recipe.domain.RecipeException;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("SF-M6R")
class RuleAstValidatorTest {

    private final RuleAstValidator validator = new RuleAstValidator(new RecipeProperties());

    @Test
    void acceptsNestedAllAny() {
        GroupCondition group = new GroupCondition(
                "ALL",
                List.of(
                        pred("T1", ComparisonOperator.GT, 1.0),
                        new GroupCondition("ANY", List.of(pred("T2", ComparisonOperator.LT, 2.0)))));
        validator.validateCondition(group);
    }

    @Test
    void acceptsValueD1D2Metrics() {
        validator.validateCondition(predMetric(SignalMetric.VALUE, ComparisonOperator.GTE, 3.0));
        validator.validateCondition(new PredicateCondition(
                "PREDICATE", SignalMetric.D1, "T1", ComparisonOperator.GT, 0.1, null, null, 0.7));
        validator.validateCondition(new PredicateCondition(
                "PREDICATE", SignalMetric.D2, "T1", ComparisonOperator.LTE, 0.2, null, null, 0.8));
    }

    @Test
    void acceptsAllSixOperators() {
        for (ComparisonOperator op : List.of(
                ComparisonOperator.GT, ComparisonOperator.GTE, ComparisonOperator.LT, ComparisonOperator.LTE)) {
            validator.validateCondition(pred("T1", op, 1.0));
        }
        validator.validateCondition(new PredicateCondition(
                "PREDICATE", SignalMetric.VALUE, "T1", ComparisonOperator.BETWEEN, null, 1.0, 2.0, null));
        validator.validateCondition(new PredicateCondition(
                "PREDICATE", SignalMetric.VALUE, "T1", ComparisonOperator.OUTSIDE, null, 1.0, 1.0, null));
    }

    @Test
    void rejectsBetweenWhenLowGreaterThanHigh() {
        assertThatThrownBy(() -> validator.validateCondition(new PredicateCondition(
                        "PREDICATE", SignalMetric.VALUE, "T1", ComparisonOperator.BETWEEN, null, 5.0, 1.0, null)))
                .isInstanceOf(RecipeException.class)
                .extracting(ex -> ((RecipeException) ex).getCode())
                .isEqualTo(RecipeErrorCode.INVALID_CONDITION_AST);
    }

    @Test
    void rejectsDepthAndChildrenLimits() {
        RuleCondition deep = pred("T1", ComparisonOperator.GT, 1.0);
        for (int i = 0; i < 4; i++) {
            deep = new GroupCondition("ALL", List.of(deep));
        }
        RuleCondition tooDeep = deep;
        assertThatThrownBy(() -> validator.validateCondition(tooDeep)).isInstanceOf(RecipeException.class);

        List<RuleCondition> children = new ArrayList<>();
        for (int i = 0; i < 17; i++) {
            children.add(pred("T" + i, ComparisonOperator.GT, 1.0));
        }
        assertThatThrownBy(() -> validator.validateCondition(new GroupCondition("ALL", children)))
                .isInstanceOf(RecipeException.class);
    }

    @Test
    void rejectsMissingMetricAndTag() {
        assertThatThrownBy(() -> validator.validateCondition(
                        new PredicateCondition("PREDICATE", null, "T1", ComparisonOperator.GT, 1.0, null, null, null)))
                .isInstanceOf(RecipeException.class);
    }

    @Test
    void rejectsInvalidAction() {
        assertThatThrownBy(() -> validator.validateAction(null)).isInstanceOf(RecipeException.class);
        assertThatThrownBy(() -> validator.validateAction(new RuleAction("VALVE", Double.NaN, null)))
                .isInstanceOf(RecipeException.class);
    }

    @Test
    void collectsReferencedTags() {
        GroupCondition group = new GroupCondition(
                "ALL", List.of(pred("B", ComparisonOperator.GT, 1.0), pred("A", ComparisonOperator.LT, 2.0)));
        assertThat(validator.referencedTagCodes(group)).containsExactly("A", "B");
    }

    @Test
    void rejectsEmptyGroup() {
        assertThatThrownBy(() -> validator.validateCondition(new GroupCondition("ALL", List.of())))
                .isInstanceOf(RecipeException.class);
    }

    private static PredicateCondition pred(String tag, ComparisonOperator op, double threshold) {
        return new PredicateCondition("PREDICATE", SignalMetric.VALUE, tag, op, threshold, null, null, null);
    }

    private static PredicateCondition predMetric(SignalMetric metric, ComparisonOperator op, double threshold) {
        return new PredicateCondition("PREDICATE", metric, "T1", op, threshold, null, null, null);
    }
}
