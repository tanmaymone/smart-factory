package com.factory.central.hmi.ast;

import com.fasterxml.jackson.annotation.JsonProperty;

/** Normalized (0–1) point within a symbol bounding box; used for {@code TRIANGLE} vertices. */
public record HmiNormPoint(@JsonProperty("x") Double x, @JsonProperty("y") Double y) {}