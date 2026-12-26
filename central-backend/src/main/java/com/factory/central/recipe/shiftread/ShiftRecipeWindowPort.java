package com.factory.central.recipe.shiftread;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface ShiftRecipeWindowPort {

    List<ShiftRecipeSummary> summarize(
            String siteId, String lineId, Instant from, Instant toExclusive, int maxRecipes, int maxRows);

    record ShiftRecipeSummary(
            UUID recipeId, String recipeCode, boolean live, List<OutcomeCount> outcomes) {}

    record OutcomeCount(String outcome, long count) {}
}
