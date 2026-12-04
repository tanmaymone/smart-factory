package com.factory.central.recipe.rule;

import com.factory.central.recipe.domain.RecipeRule;
import com.factory.central.recipe.rule.ast.RuleAstValidator;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

public final class RuleDwellCooldownTracker {

    private record DwellKey(UUID ruleId) {}

    private record DwellState(long lineEpoch, Map<String, Long> tagEpochs, Instant startedAt) {}

    private long lineEpoch;
    private final Map<String, Long> tagEpochs = new HashMap<>();
    private final Map<DwellKey, DwellState> dwellByRule = new HashMap<>();
    private final Map<UUID, Instant> lastFiredByRule = new HashMap<>();

    public void resetLineDwell() {
        lineEpoch++;
        dwellByRule.clear();
    }

    public void incrementTagEpoch(String tagCode) {
        if (tagCode == null || tagCode.isBlank()) {
            return;
        }
        tagEpochs.merge(tagCode, 1L, Long::sum);
        dwellByRule.clear();
    }

    public Map<String, Long> currentTagEpochSnapshot(Iterable<String> tagCodes) {
        Map<String, Long> out = new HashMap<>();
        if (tagCodes != null) {
            for (String code : tagCodes) {
                if (code != null) {
                    out.put(code, tagEpochs.getOrDefault(code, 0L));
                }
            }
        }
        return out;
    }

    public void resetDwellForRule(UUID ruleId) {
        dwellByRule.remove(new DwellKey(ruleId));
    }

    public boolean dwellSatisfied(RecipeRule rule, Instant eventTime, RuleAstValidator astValidator) {
        if (rule.dwellSeconds() <= 0) {
            return true;
        }
        Map<String, Long> currentTagEpochs =
                currentTagEpochSnapshot(astValidator.referencedTagCodes(rule.condition()));
        DwellKey key = new DwellKey(rule.id());
        DwellState existing = dwellByRule.get(key);
        if (existing == null || !sameEpochs(existing, lineEpoch, currentTagEpochs)) {
            dwellByRule.put(
                    new DwellKey(rule.id()),
                    new DwellState(lineEpoch, Map.copyOf(currentTagEpochs), eventTime));
            return false;
        }
        long elapsedMs = Duration.between(existing.startedAt(), eventTime).toMillis();
        return elapsedMs >= rule.dwellSeconds() * 1000L;
    }

    public boolean cooldownSatisfied(RecipeRule rule, Instant eventTime) {
        if (rule.cooldownSeconds() <= 0) {
            return true;
        }
        Instant last = lastFiredByRule.get(rule.id());
        if (last == null) {
            return true;
        }
        return Duration.between(last, eventTime).getSeconds() >= rule.cooldownSeconds();
    }

    public void recordFired(RecipeRule rule, Instant eventTime) {
        lastFiredByRule.put(rule.id(), eventTime);
    }

    private static boolean sameEpochs(DwellState existing, long currentLineEpoch, Map<String, Long> currentTagEpochs) {
        if (existing.lineEpoch() != currentLineEpoch) {
            return false;
        }
        for (var e : existing.tagEpochs().entrySet()) {
            if (!Objects.equals(currentTagEpochs.get(e.getKey()), e.getValue())) {
                return false;
            }
        }
        return true;
    }
}