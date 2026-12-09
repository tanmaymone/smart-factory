package com.factory.central.recipe.web.dto;

import jakarta.validation.constraints.NotNull;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class AutomationDtos {

    private AutomationDtos() {}

    public record LineAutomationPolicyRequest(@NotNull Boolean autoCommandEnabled) {}

    public record LineAutomationPolicyResponse(
            String siteId,
            String lineId,
            boolean globalAutoCommandEnabled,
            boolean lineAutoCommandEnabled,
            String updatedBy,
            Instant updatedAt) {}

    public record BatchAutomationToggleRequest(@NotNull Boolean autoCommandEnabled) {}

    public record BatchAutomationStatusResponse(
            UUID batchRunId,
            String siteId,
            String lineId,
            boolean globalAutoCommandEnabled,
            boolean lineAutoCommandEnabled,
            boolean batchAutoCommandEnabled,
            boolean circuitOpen,
            int consecutiveAutoFailures,
            int circuitBreakerThreshold,
            boolean effectiveAutoCommandArmed) {}

    public record AutoControlBlocker(String code, String message) {}

    public record AutoControlReadinessResponse(
            UUID batchRunId,
            boolean globalAutoCommandEnabled,
            boolean lineAutoCommandEnabled,
            boolean batchAutoCommandEnabled,
            Instant autoCommandArmedAt,
            long autoCommandArmEpoch,
            boolean circuitOpen,
            int consecutiveAutoFailures,
            int circuitBreakerThreshold,
            String recipeVersionStatus,
            String recipeOwnerActorId,
            String approvedBy,
            String edgeHealth,
            boolean ready,
            List<AutoControlBlocker> blockers) {}
}