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
        Instant createdAt) {}