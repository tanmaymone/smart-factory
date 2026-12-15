package com.factory.central.hmi.persistence;

import java.time.Instant;
import java.util.UUID;

public record HmiScreenRow(
        UUID id,
        String siteId,
        String lineId,
        String screenCode,
        String name,
        boolean isDefault,
        String ownerActorId,
        Instant createdAt,
        Instant updatedAt) {}