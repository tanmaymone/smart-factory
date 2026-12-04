package com.factory.central.command;

import java.time.Instant;
import java.util.UUID;

public interface CommandProposalHook {

    record ProposalInspection(
            UUID batchRunId, UUID recipeRuleId, String proposedValueStored, String tagCode) {}

    record ProposalClaim(
            UUID proposalId,
            UUID commandId,
            String actorId,
            String submittedValueStored,
            String tagDataType,
            Instant now) {}

    ProposalInspection inspectForCommand(
            UUID proposalId, String siteId, String lineId, String tagCode, Instant now);

    /**
     * Atomic CAS inside the same transaction as command audit insert ({@code Propagation.MANDATORY}).
     *
     * @return rows updated (0 => concurrent claim/expiry)
     */
    int claimInTransaction(ProposalClaim claim);

    void afterClaimed(ProposalClaim claim);
}