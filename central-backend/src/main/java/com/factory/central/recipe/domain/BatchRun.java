package com.factory.central.recipe.domain;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

public record BatchRun(
        UUID id,
        String siteId,
        String lineId,
        UUID recipeVersionId,
        String batchCode,
        BatchRunStatus status,
        UUID currentPhaseId,
        boolean autoCommandEnabled,
        Instant autoCommandArmedAt,
        long autoCommandArmEpoch,
        boolean autoCircuitOpen,
        Map<String, Object> batchContext,
        String createdBy,
        Instant createdAt,
        String startedBy,
        Instant startedAt,
        Instant endedAt,
        String outcomeGrade,
        String notes) {}