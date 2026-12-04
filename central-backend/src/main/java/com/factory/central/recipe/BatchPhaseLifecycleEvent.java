package com.factory.central.recipe;

import java.time.Instant;
import java.util.UUID;

public record BatchPhaseLifecycleEvent(
        UUID batchRunId,
        String siteId,
        String lineId,
        UUID recipeVersionId,
        UUID completedPhaseId,
        UUID enteredPhaseId,
        Instant occurredAt,
        TriggerKind kind) {

    public enum TriggerKind {
        PHASE_TRANSITION,
        BATCH_COMPLETED,
        BATCH_ABORTED
    }
}