package com.factory.central.recipe;

import java.util.UUID;

public record RecipeVersionProfileView(UUID id, UUID recipeId, int versionNumber, String status) {}