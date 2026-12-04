package com.factory.central.command;

import java.util.UUID;

public record CommandProvenance(
        CommandOriginType originType,
        UUID batchRunId,
        UUID recipeRuleId,
        UUID proposalId,
        UUID aiSuggestionId) {

    public static CommandProvenance operator() {
        return new CommandProvenance(CommandOriginType.OPERATOR, null, null, null, null);
    }

    public static CommandProvenance recipeProposed(UUID batchRunId, UUID recipeRuleId, UUID proposalId) {
        return new CommandProvenance(CommandOriginType.RECIPE_PROPOSED, batchRunId, recipeRuleId, proposalId, null);
    }

    public static CommandProvenance recipeAuto(UUID batchRunId, UUID recipeRuleId) {
        return new CommandProvenance(CommandOriginType.RECIPE_AUTO, batchRunId, recipeRuleId, null, null);
    }

    public static CommandProvenance aiAssisted(UUID batchRunId, UUID aiSuggestionId) {
        return new CommandProvenance(CommandOriginType.AI_ASSISTED, batchRunId, null, null, aiSuggestionId);
    }
}