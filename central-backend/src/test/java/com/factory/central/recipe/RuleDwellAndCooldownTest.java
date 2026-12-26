package com.factory.central.recipe;

import static org.assertj.core.api.Assertions.assertThat;

import com.factory.central.recipe.rule.RecipeDwellTracker;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("SF-M6R")
class RuleDwellAndCooldownTest {

    private final RecipeDwellTracker tracker = new RecipeDwellTracker();
    private final UUID recipeId = UUID.fromString("11111111-1111-4111-8111-111111111111");
    private final Instant t0 = Instant.parse("2026-01-01T00:00:00Z");

    @Test
    void dwellHoldsUntilElapsed() {
        assertThat(tracker.dwellSatisfied(recipeId, 1L, 10, t0, 0L, Map.of("T1", 0L))).isFalse();
        assertThat(tracker.dwellSatisfied(recipeId, 1L, 10, t0.plusSeconds(9), 0L, Map.of("T1", 0L))).isFalse();
        assertThat(tracker.dwellSatisfied(recipeId, 1L, 10, t0.plusSeconds(10), 0L, Map.of("T1", 0L))).isTrue();
    }

    @Test
    void dwellResetsWhenCleared() {
        tracker.dwellSatisfied(recipeId, 1L, 10, t0, 0L, Map.of());
        tracker.clearDwell(recipeId);
        assertThat(tracker.dwellSatisfied(recipeId, 1L, 10, t0.plusSeconds(20), 0L, Map.of())).isFalse();
    }

    @Test
    void cooldownSkipsUntilElapsed() {
        tracker.recordFired(recipeId, t0);
        assertThat(tracker.cooldownSatisfied(recipeId, 60, t0.plusSeconds(30))).isFalse();
        assertThat(tracker.cooldownSatisfied(recipeId, 60, t0.plusSeconds(60))).isTrue();
    }

    @Test
    void epochMismatchRestartsDwell() {
        tracker.dwellSatisfied(recipeId, 1L, 10, t0, 0L, Map.of("T1", 0L));
        assertThat(tracker.dwellSatisfied(recipeId, 1L, 10, t0.plusSeconds(10), 0L, Map.of("T1", 1L))).isFalse();
    }

    @Test
    void zeroDwellIsImmediate() {
        assertThat(tracker.dwellSatisfied(recipeId, 1L, 0, t0, 0L, Map.of())).isTrue();
    }
}
