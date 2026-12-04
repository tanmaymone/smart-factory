package com.factory.central.recipe;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

public interface BatchProfileReadPort {
    Optional<BatchRunProfileView> findBatchRun(UUID batchId);

    Map<UUID, BatchRunProfileView> findBatchRunsByIds(Collection<UUID> batchIds);

    List<BatchRunProfileView> findRunningBatches();

    Optional<RecipeVersionProfileView> findRecipeVersion(UUID recipeVersionId);

    Optional<RecipeVersionProfileView> lockRecipeVersionForUpdate(UUID recipeVersionId);

    Optional<BatchLifecycleSnapshot> lockBatchRunForShareAndReadLifecycle(UUID batchId);

    List<RecipePhaseProfileView> listPhases(UUID recipeVersionId);

    Optional<BatchExtractionSnapshot> readExtractionSnapshot(UUID batchId);

    Map<UUID, Set<UUID>> findVisitedPhaseIdsByBatchIds(Collection<UUID> batchIds);

    Set<String> resolveTrackedTags(String siteId, String lineId, UUID recipeVersionId);

    void flushSignalMetrics();

    Map<String, PhaseSignalAggregateView> aggregateSignalMetrics(
            UUID batchId, List<PhaseIntervalView> intervals, Collection<String> tagCodes);

    Map<String, BatchLiveSignalView> readLiveSignals(UUID batchId);
}