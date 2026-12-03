package com.factory.central.recipe.signal;

import com.factory.central.recipe.RecipeProperties;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

final class ActiveBatchSignalContext {

    private final UUID batchRunId;
    private final String siteId;
    private final String lineId;
    private final UUID recipeVersionId;
    private final String batchCode;
    private volatile UUID currentPhaseId;
    private final Map<String, TagSignalWindow> windows;

    ActiveBatchSignalContext(
            UUID batchRunId,
            String siteId,
            String lineId,
            UUID recipeVersionId,
            String batchCode,
            UUID currentPhaseId,
            Map<String, TagSignalWindow> windows) {
        this.batchRunId = batchRunId;
        this.siteId = siteId;
        this.lineId = lineId;
        this.recipeVersionId = recipeVersionId;
        this.batchCode = batchCode;
        this.currentPhaseId = currentPhaseId;
        this.windows = windows;
    }

    UUID batchRunId() {
        return batchRunId;
    }

    String siteId() {
        return siteId;
    }

    String lineId() {
        return lineId;
    }

    UUID recipeVersionId() {
        return recipeVersionId;
    }

    String batchCode() {
        return batchCode;
    }

    UUID currentPhaseId() {
        return currentPhaseId;
    }

    void setCurrentPhaseId(UUID currentPhaseId) {
        this.currentPhaseId = currentPhaseId;
    }

    Map<String, TagSignalWindow> windows() {
        return windows;
    }

    static ActiveBatchSignalContext fresh(
            UUID batchRunId,
            String siteId,
            String lineId,
            UUID recipeVersionId,
            String batchCode,
            UUID currentPhaseId,
            java.util.List<RecipeTrackedTagResolver.TrackedTag> tags,
            DerivativeMode mode,
            RecipeProperties.Signal props) {
        Map<String, TagSignalWindow> map = new LinkedHashMap<>();
        for (RecipeTrackedTagResolver.TrackedTag tag : tags) {
            map.put(tag.tagCode(), new TagSignalWindow(tag.tagCode(), tag.unit(), mode, props));
        }
        return new ActiveBatchSignalContext(
                batchRunId, siteId, lineId, recipeVersionId, batchCode, currentPhaseId, map);
    }
}