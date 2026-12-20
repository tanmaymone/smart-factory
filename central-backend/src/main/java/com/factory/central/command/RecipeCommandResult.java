package com.factory.central.command;

import java.util.UUID;

public sealed interface RecipeCommandResult
        permits RecipeCommandResult.Dispatched,
                RecipeCommandResult.SkippedInFlight,
                RecipeCommandResult.RejectedValidation,
                RecipeCommandResult.RejectedInterlock,
                RecipeCommandResult.BlockedCriticalTag {

    default boolean isAutoRejected() {
        return this instanceof RejectedValidation || this instanceof RejectedInterlock;
    }

    record Dispatched(UUID commandId) implements RecipeCommandResult {}

    record SkippedInFlight() implements RecipeCommandResult {}

    record RejectedValidation(UUID commandId, String reason) implements RecipeCommandResult {}

    record RejectedInterlock(UUID commandId, String reason) implements RecipeCommandResult {}

    record BlockedCriticalTag() implements RecipeCommandResult {}
}
