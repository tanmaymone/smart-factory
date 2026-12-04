package com.factory.central.recipe.rule;

import com.factory.central.recipe.signal.LineKey;
import com.factory.central.recipe.signal.TagSignalSnapshot;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

public record RuleEvalTask(
        LineKey lineKey,
        UUID batchRunId,
        UUID recipeVersionId,
        UUID currentPhaseId,
        String batchCode,
        String siteId,
        String lineId,
        String triggeringTagCode,
        Double triggeringNumericValue,
        String triggeringQuality,
        Instant sourceTimestamp,
        Map<String, TagSignalSnapshot> tagSnapshots,
        long lineDwellResetEpoch,
        Map<String, Long> tagDwellResetEpochs) {}