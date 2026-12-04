package com.factory.central.recipe;

import java.time.Instant;
import java.util.UUID;

public record BatchRunProfileView(
        UUID id,
        String siteId,
        String lineId,
        UUID recipeVersionId,
        String batchCode,
        String status,
        UUID currentPhaseId,
        Instant startedAt,
        Instant endedAt) {}