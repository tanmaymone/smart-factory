package com.factory.central.recipe;

import static org.assertj.core.api.Assertions.assertThat;

import com.factory.central.recipe.domain.Recipe;
import com.factory.central.recipe.domain.RecipeVersion;
import com.factory.central.recipe.domain.RecipeVersionStatus;
import com.factory.central.recipe.rule.ast.ComparisonOperator;
import com.factory.central.recipe.rule.ast.PredicateCondition;
import com.factory.central.recipe.rule.ast.RuleAction;
import com.factory.central.recipe.rule.ast.SignalMetric;
import com.factory.central.recipe.service.RecipeVersionCanonicalHash;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("SF-M6R")
class RecipeVersionCanonicalHashTest {

    private final RecipeVersionCanonicalHash hash = new RecipeVersionCanonicalHash(new ObjectMapper());

    @Test
    void producesStableSha256() {
        Recipe recipe = recipe();
        RecipeVersion version = version(pred(80.0));
        String first = hash.compute(recipe, version);
        String second = hash.compute(recipe, version);
        assertThat(first).isEqualTo(second).hasSize(64).matches("[0-9a-f]+");
    }

    @Test
    void conditionChangeChangesHash() {
        Recipe recipe = recipe();
        String a = hash.compute(recipe, version(pred(80.0)));
        String b = hash.compute(recipe, version(pred(81.0)));
        assertThat(a).isNotEqualTo(b);
    }

    private static Recipe recipe() {
        return new Recipe(
                UUID.fromString("11111111-1111-4111-8111-111111111111"),
                "INDORE",
                "LINE-01",
                "RCP-01",
                "Cut feed",
                null,
                "admin",
                Instant.EPOCH,
                false,
                null,
                0L,
                null,
                null,
                null,
                0);
    }

    private static RecipeVersion version(PredicateCondition condition) {
        return new RecipeVersion(
                UUID.fromString("22222222-2222-4222-8222-222222222222"),
                UUID.fromString("11111111-1111-4111-8111-111111111111"),
                1,
                RecipeVersionStatus.DRAFT,
                condition,
                new RuleAction("VALVE_101_POS", 35.0, 5.0),
                10,
                60,
                5.0,
                null,
                "creator",
                Instant.EPOCH,
                null,
                null);
    }

    private static PredicateCondition pred(double threshold) {
        return new PredicateCondition(
                "PREDICATE", SignalMetric.VALUE, "REACTOR_TEMP_C", ComparisonOperator.GT, threshold, null, null, null);
    }
}
