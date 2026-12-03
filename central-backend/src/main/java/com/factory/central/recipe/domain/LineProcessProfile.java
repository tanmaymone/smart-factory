package com.factory.central.recipe.domain;

import java.time.Instant;

public record LineProcessProfile(
        String siteId,
        String lineId,
        String processType,
        String unitOperations,
        String utilitiesSummary,
        String vesselConstraints,
        String safetyNotes,
        String ownerActorId,
        Instant updatedAt) {}