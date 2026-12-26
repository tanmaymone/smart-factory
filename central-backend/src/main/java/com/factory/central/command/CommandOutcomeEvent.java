package com.factory.central.command;

import java.time.Instant;
import java.util.UUID;

public record CommandOutcomeEvent(
        UUID commandId,
        UUID recipeId,
        UUID recipeVersionId,
        CommandOriginType originType,
        CommandStatus status,
        Instant commandCreatedAt) {}
