package com.factory.central.recipe;

import java.util.List;
import java.util.UUID;

public record RecipePhaseProfileView(
        UUID id,
        UUID recipeVersionId,
        int sequenceOrder,
        String phaseCode,
        String name,
        Integer targetDurationSec,
        List<TargetSetpointView> targetSetpoints,
        List<String> allowedManipulatedTags) {}