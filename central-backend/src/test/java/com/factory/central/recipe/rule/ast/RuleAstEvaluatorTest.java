package com.factory.central.recipe.rule.ast;

import com.factory.central.recipe.signal.DerivativeMode;
import com.factory.central.recipe.signal.SignalStatus;
import com.factory.central.recipe.signal.TagSignalSnapshot;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("SF-M63")
class RuleAstEvaluatorTest {

    @Test
    void evaluatesAllGroup() {
        PredicateCondition pred =
                new PredicateCondition("PREDICATE", SignalMetric.VALUE, "T1", ComparisonOperator.GT, 5.0, null, null, null);
        GroupCondition group = new GroupCondition("ALL", List.of(pred));
        TagSignalSnapshot snap = new TagSignalSnapshot(
                "T1", "C", DerivativeMode.LINEAR, SignalStatus.VALID, 10.0,
                null, null, null, 5, 5, 60, true, Instant.now(), null, null, null, 0);
        boolean result = RuleAstEvaluator.evaluate(
                group, "T1", 10.0, snap, Map.of("T1", snap), Instant.now(), Instant.now(), Map.of(), 0.7);
        assertThat(result).isTrue();
    }
}