package com.factory.central.command;

import java.time.Instant;
import java.util.UUID;

public record CommandOutcomeEvent(
        UUID commandId,
        UUID batchRunId,
        UUID recipeRuleId,
        CommandOriginType originType,
        CommandStatus status,
        Instant commandCreatedAt) {}