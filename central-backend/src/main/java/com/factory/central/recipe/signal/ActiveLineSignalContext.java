package com.factory.central.recipe.signal;

import com.factory.central.recipe.RecipeProperties;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class ActiveLineSignalContext {

    public record LiveRecipe(UUID recipeId, UUID liveVersionId, long liveEpoch, String code) {}

    private final String siteId;
    private final String lineId;
    private final Map<UUID, LiveRecipe> liveRecipes;
    private final Map<String, TagSignalWindow> windows;

    ActiveLineSignalContext(
            String siteId,
            String lineId,
            Map<UUID, LiveRecipe> liveRecipes,
            Map<String, TagSignalWindow> windows) {
        this.siteId = siteId;
        this.lineId = lineId;
        this.liveRecipes = liveRecipes;
        this.windows = windows;
    }

    String siteId() {
        return siteId;
    }

    String lineId() {
        return lineId;
    }

    public Map<UUID, LiveRecipe> liveRecipes() {
        return liveRecipes;
    }

    Map<String, TagSignalWindow> windows() {
        return windows;
    }

    static ActiveLineSignalContext fresh(
            String siteId,
            String lineId,
            List<LiveRecipe> live,
            List<RecipeTrackedTagResolver.TrackedTag> tags,
            DerivativeMode mode,
            RecipeProperties.Signal props) {
        Map<UUID, LiveRecipe> recipes = new LinkedHashMap<>();
        for (LiveRecipe recipe : live) {
            recipes.put(recipe.recipeId(), recipe);
        }
        Map<String, TagSignalWindow> map = new LinkedHashMap<>();
        for (RecipeTrackedTagResolver.TrackedTag tag : tags) {
            map.put(tag.tagCode(), new TagSignalWindow(tag.tagCode(), tag.unit(), mode, props));
        }
        return new ActiveLineSignalContext(siteId, lineId, Map.copyOf(recipes), map);
    }
}
