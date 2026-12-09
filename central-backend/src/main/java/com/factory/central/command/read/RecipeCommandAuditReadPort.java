package com.factory.central.command.read;

import java.util.Collection;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Narrow read-only export for recipe promotion proof and rule execution log enrichment. */
public interface RecipeCommandAuditReadPort {

    Map<UUID, CommandStatusSnapshot> findStatusesByCommandIds(Collection<UUID> commandIds);

    Set<UUID> findAckedRecipeRuleIds(Collection<UUID> recipeRuleIds);

    record CommandStatusSnapshot(String status, String rejectionReason) {}
}