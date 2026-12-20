package com.factory.central.recipe.domain;

import java.time.Instant;
import java.util.UUID;

public record Recipe(
        UUID id,
        String siteId,
        String lineId,
        String code,
        String name,
        String description,
        String ownerActorId,
        Instant createdAt,
        boolean live,
        UUID liveVersionId,
        long liveEpoch,
        String liveChangedBy,
        Instant liveChangedAt,
        String notLiveReason,
        int consecutiveAutoFailures) {}
