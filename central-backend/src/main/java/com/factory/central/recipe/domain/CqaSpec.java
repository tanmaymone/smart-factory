package com.factory.central.recipe.domain;

public record CqaSpec(String metric, String unit, Double targetMin, Double targetMax, String notes) {}