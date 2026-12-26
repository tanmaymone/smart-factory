package com.factory.central.recipe.domain;

public record RecipeAction(String targetTagCode, Double targetValue, Double maxDeltaPerCommand) {}
