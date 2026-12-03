package com.factory.central.recipe.domain;

public record TargetSetpoint(String tagCode, double targetValue, Double tolerance, String unit) {}