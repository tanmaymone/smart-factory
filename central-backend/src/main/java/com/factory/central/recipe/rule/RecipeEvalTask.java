package com.factory.central.recipe.rule;

import com.factory.central.recipe.signal.LineKey;
import com.factory.central.recipe.signal.TagSignalSnapshot;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

public record RecipeEvalTask(
        LineKey lineKey,
        UUID recipeId,
        UUID liveVersionId,
        long liveEpoch,
        String recipeCode,
        String siteId,
        String lineId,
        String triggeringTagCode,
        Double triggeringNumericValue,
        String triggeringQuality,
        Instant sourceTimestamp,
        Map<String, TagSignalSnapshot> tagSnapshots,
        long lineDwellResetEpoch,
        Map<String, Long> tagDwellResetEpochs) {}
