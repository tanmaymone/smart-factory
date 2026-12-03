package com.factory.central.recipe.domain;

public record ControlEffect(
        String targetTagCode, ControlDirection direction, Double deadTimeSec, String gainNote) {}