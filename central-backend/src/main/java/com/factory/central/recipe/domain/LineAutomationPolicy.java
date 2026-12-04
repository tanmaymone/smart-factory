package com.factory.central.recipe.domain;

import java.time.Instant;

public record LineAutomationPolicy(
        String siteId, String lineId, boolean autoCommandEnabled, String updatedBy, Instant updatedAt) {}