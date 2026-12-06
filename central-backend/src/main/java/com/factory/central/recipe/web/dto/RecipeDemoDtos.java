package com.factory.central.recipe.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;

public final class RecipeDemoDtos {

    private RecipeDemoDtos() {}

    public record RecipeDemoStatusResponse(boolean enabled) {}

    public record RecipeDemoSeedRequest(
            @NotBlank @Size(max = 64) String siteId, @NotBlank @Size(max = 64) String lineId) {}

    public record RecipeDemoSeedResponse(
            UUID recipeId,
            UUID versionId,
            UUID phaseId,
            List<UUID> ruleIds,
            boolean seeded) {}
}