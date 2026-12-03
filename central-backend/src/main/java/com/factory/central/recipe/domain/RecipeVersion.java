package com.factory.central.recipe.domain;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record RecipeVersion(
        UUID id,
        UUID recipeId,
        int versionNumber,
        RecipeVersionStatus status,
        String productFamily,
        List<CqaSpec> cqa,
        List<FailureModeSpec> failureModes,
        String configHash,
        String createdBy,
        Instant createdAt,
        String approvedBy,
        Instant approvedAt) {}