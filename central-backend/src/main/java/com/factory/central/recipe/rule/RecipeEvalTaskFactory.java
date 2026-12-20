package com.factory.central.recipe.rule;

import com.factory.central.recipe.signal.LineKey;
import com.factory.central.recipe.signal.TagSignalSnapshot;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
public class RecipeEvalTaskFactory {

    private final DwellEpochRegistry dwellEpochRegistry;

    public RecipeEvalTaskFactory(DwellEpochRegistry dwellEpochRegistry) {
        this.dwellEpochRegistry = dwellEpochRegistry;
    }

    public RecipeEvalTask capture(
            LineKey lineKey,
            UUID recipeId,
            UUID liveVersionId,
            long liveEpoch,
            String recipeCode,
            String siteId,
            String lineId,
            String tagCode,
            Double value,
            String quality,
            Instant sourceTimestamp,
            Map<String, TagSignalSnapshot> snapshots) {
        long lineEpoch = dwellEpochRegistry.currentLineEpoch(lineKey);
        Map<String, Long> tagEpochs = dwellEpochRegistry.snapshotTagEpochs(lineKey, snapshots.keySet());
        return new RecipeEvalTask(
                lineKey,
                recipeId,
                liveVersionId,
                liveEpoch,
                recipeCode,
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
