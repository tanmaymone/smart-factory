package com.factory.central.recipe.rule;

import com.factory.central.recipe.signal.LineKey;
import com.factory.central.recipe.signal.TagSignalSnapshot;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
public class RuleEvalTaskFactory {

    private final DwellEpochRegistry dwellEpochRegistry;

    public RuleEvalTaskFactory(DwellEpochRegistry dwellEpochRegistry) {
        this.dwellEpochRegistry = dwellEpochRegistry;
    }

    public RuleEvalTask capture(
            LineKey lineKey,
            UUID batchRunId,
            UUID recipeVersionId,
            UUID currentPhaseId,
            String batchCode,
            String siteId,
            String lineId,
            String tagCode,
            Double value,
            String quality,
            Instant sourceTimestamp,
            Map<String, TagSignalSnapshot> snapshots) {
        long lineEpoch = dwellEpochRegistry.currentLineEpoch(lineKey);
        Map<String, Long> tagEpochs = dwellEpochRegistry.snapshotTagEpochs(lineKey, snapshots.keySet());
        return new RuleEvalTask(
                lineKey,
                batchRunId,
                recipeVersionId,
                currentPhaseId,
                batchCode,
                siteId,
                lineId,
                tagCode,
                value,
                quality,
                sourceTimestamp,
                Map.copyOf(snapshots),
                lineEpoch,
                Map.copyOf(tagEpochs));
    }
}