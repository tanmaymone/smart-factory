package com.factory.central.recipe.domain;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record TagProcessSemantics(
        UUID tagId,
        String siteId,
        String lineId,
        String tagCode,
        UUID equipmentId,
        String equipmentLabel,
        SignalRole signalRole,
        List<ControlEffect> controlEffects,
        String operatingNotes,
        String ownerActorId,
        Instant updatedAt) {}