package com.factory.central.recipe.rule.ast;

import com.factory.central.recipe.RecipeProperties;
import com.factory.central.recipe.domain.RuleExecutionMode;
import com.factory.central.recipe.domain.RecipeException;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Tag("SF-M63")
class RuleAstValidatorTest {

  private final RuleAstValidator validator = new RuleAstValidator(new RecipeProperties());

    @Test
    void rejectsEmptyGroup() {
        GroupCondition group = new GroupCondition("ALL", List.of());
        assertThatThrownBy(() -> validator.validateCondition(group)).isInstanceOf(RecipeException.class);
    }

    @Test
    void validatesPredicateThreshold() {
        PredicateCondition pred = new PredicateCondition(
                "PREDICATE",
                SignalMetric.VALUE,
                "TEMP",
                ComparisonOperator.GT,
                10.0,
                null,
                null,
                null);
        validator.validateCondition(pred);
        validator.validateAutoLimits(null, null, null, RuleExecutionMode.SHADOW);
    }
}