package com.factory.central.command;

import java.util.UUID;

public record RecipeCommandExecutionResult(
        UUID commandId,
        CommandStatus status,
        String errorCode,
        String message) {

    public static RecipeCommandExecutionResult accepted(UUID commandId) {
        return new RecipeCommandExecutionResult(
                commandId, CommandStatus.VALIDATED_DISPATCHED, null, null);
    }

    public static RecipeCommandExecutionResult rejected(
            UUID commandId, CommandStatus status, String errorCode, String message) {
        return new RecipeCommandExecutionResult(commandId, status, errorCode, message);
    }
}