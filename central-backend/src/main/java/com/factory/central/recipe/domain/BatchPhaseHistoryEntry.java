package com.factory.central.recipe.domain;

import java.time.Instant;
import java.util.UUID;

public record BatchPhaseHistoryEntry(
        UUID id,
        UUID batchRunId,
        UUID fromPhaseId,
        UUID toPhaseId,
        PhaseTransitionSource transitionSource,
        String actorOrRuleId,
        Instant transitionedAt) {}