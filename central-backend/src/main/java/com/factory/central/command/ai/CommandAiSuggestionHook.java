package com.factory.central.command.ai;

import java.time.Instant;
import java.util.UUID;

public interface CommandAiSuggestionHook {

    SuggestionInspectionResult inspectForCommand(
            UUID aiSuggestionId,
            Integer aiSuggestionActionIndex,
            String siteId,
            String lineId,
            String resolvedTagCode,
            Instant now);

    ClaimResult claimInTransaction(SuggestionClaim claim);

    void afterClaimed(SuggestionClaimedEvent event);

    record SuggestionClaim(
            UUID aiSuggestionId,
            int matchedActionIndex,
            UUID commandId,
            String actorId,
            String submittedValueStored,
            String tagDataType,
            Instant now) {}

    record SuggestionClaimedEvent(
            UUID aiSuggestionId,
            UUID batchRunId,
            String siteId,
            String lineId,
            String status,
            UUID commandId,
            String reviewedBy) {}

    sealed interface SuggestionInspectionResult permits SuggestionInspectionResult.Valid, SuggestionInspectionResult.Rejected {

        record Valid(UUID batchRunId, int matchedActionIndex, String matchedProposedValueStored, String tagCode)
                implements SuggestionInspectionResult {}

        record Rejected(String code, String message, int httpStatus) implements SuggestionInspectionResult {}
    }

    sealed interface ClaimResult permits ClaimResult.Claimed, ClaimResult.NotClaimed {

        record Claimed(SuggestionClaimedEvent event) implements ClaimResult {}

        record NotClaimed(String code, String message, int httpStatus) implements ClaimResult {}
    }
}