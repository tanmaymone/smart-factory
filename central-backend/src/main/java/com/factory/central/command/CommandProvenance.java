package com.factory.central.command;

import java.util.UUID;

public record CommandProvenance(
        CommandOriginType originType,
        UUID batchRunId,
        UUID recipeRuleId,
        UUID proposalId,
        UUID aiSuggestionId,
        UUID recipeId,
        UUID recipeVersionId) {

    public static CommandProvenance operator() {
        return new CommandProvenance(CommandOriginType.OPERATOR, null, null, null, null, null, null);
    }

    public static CommandProvenance recipeAuto(UUID recipeId, UUID recipeVersionId) {
        return new CommandProvenance(
                CommandOriginType.RECIPE_AUTO, null, null, null, null, recipeId, recipeVersionId);
    }

    public static CommandProvenance historical(
            CommandOriginType originType,
            UUID batchRunId,
            UUID recipeRuleId,
            UUID proposalId,
            UUID aiSuggestionId,
            UUID recipeId,
            UUID recipeVersionId) {
        return new CommandProvenance(
                originType, batchRunId, recipeRuleId, proposalId, aiSuggestionId, recipeId, recipeVersionId);
    }
}
