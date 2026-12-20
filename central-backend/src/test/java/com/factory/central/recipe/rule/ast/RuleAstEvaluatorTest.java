package com.factory.central.recipe.rule.ast;

import static org.assertj.core.api.Assertions.assertThat;

import com.factory.central.recipe.signal.DerivativeMode;
import com.factory.central.recipe.signal.SignalStatus;
import com.factory.central.recipe.signal.TagSignalSnapshot;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("SF-M6R")
class RuleAstEvaluatorTest {

    @Test
    void allGroupTrueWhenEveryChildMatches() {
        GroupCondition group = new GroupCondition("ALL", List.of(pred("T1", ComparisonOperator.GT, 5.0)));
        assertThat(eval(group, snap("T1", 10.0, 0.5, 0.01, 0.9, true))).isTrue();
    }

    @Test
    void allGroupFalseWhenAnyChildFails() {
        GroupCondition group = new GroupCondition(
                "ALL",
                List.of(pred("T1", ComparisonOperator.GT, 5.0), pred("T1", ComparisonOperator.LT, 1.0)));
        assertThat(eval(group, snap("T1", 10.0, 0.5, 0.01, 0.9, true))).isFalse();
    }

    @Test
    void anyGroupTrueWhenOneChildMatches() {
        GroupCondition group = new GroupCondition(
                "ANY",
                List.of(pred("T1", ComparisonOperator.LT, 1.0), pred("T1", ComparisonOperator.GT, 5.0)));
        assertThat(eval(group, snap("T1", 10.0, 0.5, 0.01, 0.9, true))).isTrue();
    }

    @Test
    void d1RequiresR2Gate() {
        PredicateCondition d1 = new PredicateCondition(
                "PREDICATE", SignalMetric.D1, "T1", ComparisonOperator.GT, 0.1, null, null, 0.8);
        assertThat(eval(d1, snap("T1", 10.0, 0.5, 0.01, 0.9, true))).isTrue();
        assertThat(eval(d1, snap("T1", 10.0, 0.5, 0.01, 0.5, true))).isFalse();
    }

    @Test
    void d2RequiresValidSnapshot() {
        PredicateCondition d2 = new PredicateCondition(
                "PREDICATE", SignalMetric.D2, "T1", ComparisonOperator.LT, 1.0, null, null, 0.7);
        assertThat(eval(d2, snap("T1", 10.0, 0.5, 0.01, 0.9, false))).isFalse();
    }

    @Test
    void missingSnapshotIsFalse() {
        PredicateCondition value = pred("MISSING", ComparisonOperator.GT, 1.0);
        assertThat(RuleAstEvaluator.evaluate(value, "T1", 10.0, snap("T1", 10.0, null, null, null, true), Map.of(), 0.7))
                .isFalse();
    }

    @Test
    void betweenAndOutsideOperators() {
        PredicateCondition between = new PredicateCondition(
                "PREDICATE", SignalMetric.VALUE, "T1", ComparisonOperator.BETWEEN, null, 1.0, 5.0, null);
        PredicateCondition outside = new PredicateCondition(
                "PREDICATE", SignalMetric.VALUE, "T1", ComparisonOperator.OUTSIDE, null, 1.0, 5.0, null);
        TagSignalSnapshot snap = snap("T1", 3.0, null, null, null, true);
        assertThat(eval(between, snap)).isTrue();
        assertThat(eval(outside, snap)).isFalse();
    }

    @Test
    void nullConditionIsFalse() {
        assertThat(RuleAstEvaluator.evaluate(null, "T1", 1.0, null, Map.of(), 0.7)).isFalse();
    }

    private static boolean eval(RuleCondition condition, TagSignalSnapshot snap) {
        return RuleAstEvaluator.evaluate(
                condition, snap.tagCode(), snap.filteredValue(), snap, Map.of(snap.tagCode(), snap), 0.7);
    }

    private static PredicateCondition pred(String tag, ComparisonOperator op, double threshold) {
        return new PredicateCondition("PREDICATE", SignalMetric.VALUE, tag, op, threshold, null, null, null);
    }

    private static TagSignalSnapshot snap(
            String tag, Double value, Double d1, Double d2, Double r2, boolean valid) {
        return new TagSignalSnapshot(
                tag,
                "C",
                DerivativeMode.LINEAR,
                valid ? SignalStatus.VALID : SignalStatus.WARMING_UP,
                value,
                d1,
                d2,
                r2,
                5,
                3,
                60,
                valid,
                Instant.now(),
                Instant.now(),
                null,
                null,
                0);
    }
}
