package com.factory.central.recipe.domain;

import java.util.List;
import java.util.UUID;

public record RecipePhase(
        UUID id,
        UUID recipeVersionId,
        int sequenceOrder,
        String phaseCode,
        String name,
        String phaseObjective,
        String entryCriteria,
        String exitCriteria,
        Integer targetDurationSec,
        Integer maxDurationSec,
        List<TargetSetpoint> targetSetpoints,
        List<String> allowedManipulatedTags) {}