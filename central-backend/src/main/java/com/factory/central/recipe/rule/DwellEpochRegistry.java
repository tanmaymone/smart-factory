package com.factory.central.recipe.rule;

import com.factory.central.recipe.signal.LineKey;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;

/**
 * Lightweight per-line/tag dwell epoch counters shared by {@code BatchSignalEngine} (resets on
 * BAD/replay/edge events) and {@code RecipeRuleEvaluatorService} (snapshot for rule tasks). No
 * dependencies on command, registry liveness, or eval dispatch — breaks Spring init cycles.
 */
@Component
public class DwellEpochRegistry {

    private final ConcurrentHashMap<LineKey, Long> lineEpoch = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Long> tagEpoch = new ConcurrentHashMap<>();

    public long currentLineEpoch(LineKey lineKey) {
        return lineEpoch.getOrDefault(lineKey, 0L);
    }

    public void resetLineDwell(LineKey lineKey) {
        lineEpoch.merge(lineKey, 1L, Long::sum);
    }

    public void resetTagDwell(LineKey lineKey, String tagCode) {
        tagEpoch.merge(tagKey(lineKey, tagCode), 1L, Long::sum);
    }

    public long tagEpoch(LineKey lineKey, String tagCode) {
        return tagEpoch.getOrDefault(tagKey(lineKey, tagCode), 0L);
    }

    public Map<String, Long> snapshotTagEpochs(LineKey lineKey, Set<String> tagCodes) {
        Map<String, Long> out = new HashMap<>();
        if (tagCodes == null) {
            return Map.of();
        }
        for (String code : tagCodes) {
            out.put(code, tagEpoch(lineKey, code));
        }
        return Map.copyOf(out);
    }

    private static String tagKey(LineKey lineKey, String tagCode) {
        return lineKey.siteId() + "|" + lineKey.lineId() + "|" + tagCode;
    }
}