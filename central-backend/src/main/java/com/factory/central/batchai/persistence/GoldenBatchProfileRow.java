package com.factory.central.batchai.persistence;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record GoldenBatchProfileRow(
        UUID id,
        UUID recipeVersionId,
        String name,
        String notes,
        List<UUID> sourceBatchIds,
        String envelopesJson,
        String approvedBy,
        Instant approvedAt,
        boolean active,
        String updatedBy,
        Instant updatedAt) {}