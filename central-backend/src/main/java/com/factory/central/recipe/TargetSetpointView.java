package com.factory.central.recipe;

public record TargetSetpointView(String tagCode, double targetValue, Double tolerance, String unit) {}