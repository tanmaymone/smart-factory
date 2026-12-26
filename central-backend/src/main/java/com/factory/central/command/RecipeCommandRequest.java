package com.factory.central.command;

import com.fasterxml.jackson.databind.JsonNode;
import java.time.Instant;
import java.util.UUID;

public record RecipeCommandRequest(
        String siteId,
        String lineId,
        UUID tagId,
        String tagCode,
        JsonNode targetValue,
        String requestedBy,
        String reason,
        CommandProvenance provenance,
        Instant minCreatedAt) {}
