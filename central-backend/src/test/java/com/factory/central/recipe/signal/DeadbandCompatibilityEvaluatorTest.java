package com.factory.central.recipe.signal;

import static org.assertj.core.api.Assertions.assertThat;

import com.factory.central.recipe.RecipeProperties;
import com.factory.central.recipe.rule.ast.ComparisonOperator;
import com.factory.central.recipe.rule.ast.PredicateCondition;
import com.factory.central.recipe.rule.ast.RuleAstValidator;
import com.factory.central.recipe.rule.ast.SignalMetric;
import com.factory.central.registry.RegistryLifecycle;
import com.factory.central.registry.RegistryScopeLookup;
import com.factory.central.registry.RegistryScopeLookup.LineTagInfo;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("SF-M6R")
class DeadbandCompatibilityEvaluatorTest {

    @Test
    void coarseDeadbandWarnsOnD1() {
        DeadbandCompatibilityEvaluator evaluator = evaluator(tag(2.0, 0.0, 10.0));
        PredicateCondition d1 = new PredicateCondition(
                "PREDICATE", SignalMetric.D1, "REACTOR_TEMP_C", ComparisonOperator.GT, 0.1, null, null, 0.7);
        assertThat(evaluator.evaluate("INDORE", "LINE-01", d1)).isNotEmpty();
    }

    @Test
    void valueOnlyDoesNotWarn() {
        DeadbandCompatibilityEvaluator evaluator = evaluator(tag(2.0, 0.0, 10.0));
        PredicateCondition value = new PredicateCondition(
                "PREDICATE", SignalMetric.VALUE, "REACTOR_TEMP_C", ComparisonOperator.GT, 80.0, null, null, null);
        assertThat(evaluator.evaluate("INDORE", "LINE-01", value)).isEmpty();
    }

    @Test
    void missingTagDoesNotWarn() {
        DeadbandCompatibilityEvaluator evaluator =
                new DeadbandCompatibilityEvaluator(new StubLookup(null), new RecipeProperties(), new RuleAstValidator(new RecipeProperties()));
        PredicateCondition d1 = new PredicateCondition(
                "PREDICATE", SignalMetric.D1, "REACTOR_TEMP_C", ComparisonOperator.GT, 0.1, null, null, 0.7);
        assertThat(evaluator.evaluate("INDORE", "LINE-01", d1)).isEmpty();
    }

    private static DeadbandCompatibilityEvaluator evaluator(LineTagInfo tag) {
        RecipeProperties props = new RecipeProperties();
        return new DeadbandCompatibilityEvaluator(new StubLookup(tag), props, new RuleAstValidator(props));
    }

    private record StubLookup(LineTagInfo tag) implements RegistryScopeLookup {
        @Override
        public Optional<LineScopeInfo> findLine(String siteId, String lineId) {
            return Optional.empty();
        }

        @Override
        public Optional<SiteScopeInfo> findSite(String siteId) {
            return Optional.empty();
        }

        @Override
        public Optional<TagScopeInfo> findTag(java.util.UUID tagId) {
            return Optional.empty();
        }

        @Override
        public Optional<LineTagInfo> findLineTag(java.util.UUID tagId) {
            return Optional.empty();
        }

        @Override
        public Optional<LineTagInfo> findLineTagByCode(String siteId, String lineId, String tagCode) {
            return Optional.ofNullable(tag);
        }

        @Override
        public java.util.List<LineTagInfo> listLineTags(String siteId, String lineId) {
            return tag == null ? java.util.List.of() : java.util.List.of(tag);
        }
    }

    private static LineTagInfo tag(double deadband, double min, double max) {
        return new LineTagInfo(
                UUID.randomUUID(),
                "INDORE",
                "LINE-01",
                "REACTOR_TEMP_C",
                "temp",
                "FLOAT",
                "C",
                min,
                max,
                deadband,
                false,
                false,
                RegistryLifecycle.ACTIVE);
    }
}
