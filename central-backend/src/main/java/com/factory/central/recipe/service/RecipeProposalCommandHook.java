package com.factory.central.recipe.service;

import com.factory.central.command.CommandProposalHook;
import com.factory.central.recipe.domain.ProposalStatus;
import com.factory.central.recipe.domain.RecipeCommandProposal;
import com.factory.central.recipe.domain.RecipeErrorCode;
import com.factory.central.recipe.domain.RecipeException;
import com.factory.central.recipe.persistence.RecipeCommandProposalJdbcRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Component
public class RecipeProposalCommandHook implements CommandProposalHook {

    private final RecipeCommandProposalJdbcRepository proposalRepository;
    private final RecipeProposalService proposalService;

    public RecipeProposalCommandHook(
            RecipeCommandProposalJdbcRepository proposalRepository, RecipeProposalService proposalService) {
        this.proposalRepository = proposalRepository;
        this.proposalService = proposalService;
    }

    @Override
    @Transactional(readOnly = true)
    public ProposalInspection inspectForCommand(
            UUID proposalId, String siteId, String lineId, String tagCode, Instant now) {
        RecipeCommandProposal proposal = proposalRepository
                .findById(proposalId)
                .orElseThrow(() -> new RecipeException(RecipeErrorCode.PROPOSAL_NOT_FOUND, "Proposal not found", HttpStatus.NOT_FOUND));
        if (!proposal.siteId().equals(siteId)
                || !proposal.lineId().equals(lineId)
                || !proposal.tagCode().equalsIgnoreCase(tagCode)) {
            throw new RecipeException(
                    RecipeErrorCode.PROPOSAL_MISMATCH,
                    "Proposal tag/line mismatch",
                    HttpStatus.UNPROCESSABLE_ENTITY);
        }
        if (proposal.status() != ProposalStatus.PENDING) {
            throw new RecipeException(RecipeErrorCode.PROPOSAL_NOT_PENDING, "Proposal not pending", HttpStatus.CONFLICT);
        }
        if (!proposal.expiresAt().isAfter(now)) {
            throw new RecipeException(RecipeErrorCode.PROPOSAL_EXPIRED, "Proposal expired", HttpStatus.CONFLICT);
        }
        return new ProposalInspection(
                proposal.batchRunId(), proposal.recipeRuleId(), proposal.proposedValue(), proposal.tagCode());
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public int claimInTransaction(ProposalClaim claim) {
        String stored = proposalRepository
                .findById(claim.proposalId())
                .map(RecipeCommandProposal::proposedValue)
                .orElse("");
        ProposalStatus status = valuesEqual(claim.submittedValueStored(), stored, claim.tagDataType())
                ? ProposalStatus.ACCEPTED
                : ProposalStatus.MODIFIED_ACCEPTED;
        return proposalRepository.claimInTransaction(claim.proposalId(), status, claim.commandId(), claim.actorId(), claim.now());
    }

    @Override
    public void afterClaimed(ProposalClaim claim) {
        proposalRepository
                .findById(claim.proposalId())
                .ifPresent(proposalService::publishProposalUpdated);
    }

    private static boolean valuesEqual(String submitted, String stored, String dataType) {
        if (submitted == null || stored == null) {
            return false;
        }
        if ("INT".equalsIgnoreCase(dataType)) {
            return submitted.trim().equals(stored.trim());
        }
        try {
            return new BigDecimal(submitted.trim()).compareTo(new BigDecimal(stored.trim())) == 0;
        } catch (NumberFormatException ex) {
            return submitted.trim().equals(stored.trim());
        }
    }
}