package com.factory.central.recipe.rule;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;

@Component
public class RecipeDwellTracker {

    private record DwellState(long liveEpoch, long lineEpoch, Map<String, Long> tagEpochs, Instant startedAt) {}

    private final ConcurrentHashMap<UUID, DwellState> dwellByRecipe = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<UUID, Instant> lastFiredByRecipe = new ConcurrentHashMap<>();

    public void resetRecipe(UUID recipeId) {
        dwellByRecipe.remove(recipeId);
        lastFiredByRecipe.remove(recipeId);
    }

    public boolean dwellSatisfied(
            UUID recipeId,
            long liveEpoch,
            int dwellSeconds,
            Instant eventTime,
            long lineEpoch,
            Map<String, Long> tagEpochs) {
        if (dwellSeconds <= 0) {
            return true;
        }
        DwellState existing = dwellByRecipe.get(recipeId);
        if (existing == null
                || existing.liveEpoch() != liveEpoch
                || existing.lineEpoch() != lineEpoch
                || !sameEpochs(existing.tagEpochs(), tagEpochs)) {
            dwellByRecipe.put(recipeId, new DwellState(liveEpoch, lineEpoch, Map.copyOf(tagEpochs), eventTime));
            return false;
        }
        return Duration.between(existing.startedAt(), eventTime).toMillis() >= dwellSeconds * 1000L;
    }

    public void clearDwell(UUID recipeId) {
        dwellByRecipe.remove(recipeId);
    }

    public boolean cooldownSatisfied(UUID recipeId, int cooldownSeconds, Instant eventTime) {
        if (cooldownSeconds <= 0) {
            return true;
        }
        Instant last = lastFiredByRecipe.get(recipeId);
        if (last == null) {
            return true;
        }
        return Duration.between(last, eventTime).getSeconds() >= cooldownSeconds;
    }

    public void recordFired(UUID recipeId, Instant eventTime) {
        lastFiredByRecipe.put(recipeId, eventTime);
        dwellByRecipe.remove(recipeId);
    }

    private static boolean sameEpochs(Map<String, Long> left, Map<String, Long> right) {
        if (left.size() != right.size()) {
            return false;
        }
        for (var e : left.entrySet()) {
            if (!Objects.equals(right.get(e.getKey()), e.getValue())) {
                return false;
            }
        }
        return true;
    }
}
