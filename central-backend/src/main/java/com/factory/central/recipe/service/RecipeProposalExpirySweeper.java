package com.factory.central.recipe.service;

import com.factory.central.recipe.RecipeProperties;
import com.factory.central.recipe.domain.RecipeCommandProposal;
import com.factory.central.recipe.persistence.RecipeCommandProposalJdbcRepository;
import java.time.Clock;
import java.time.Instant;
import org.springframework.stereotype.Component;

@Component
public class RecipeProposalExpirySweeper {

    private final RecipeCommandProposalJdbcRepository proposalRepository;
    private final RecipeProposalService proposalService;
    private final RecipeProperties properties;
    private final Clock clock;

    public RecipeProposalExpirySweeper(
            RecipeCommandProposalJdbcRepository proposalRepository,
            RecipeProposalService proposalService,
            RecipeProperties properties,
            Clock clock) {
        this.proposalRepository = proposalRepository;
        this.proposalService = proposalService;
        this.properties = properties;
        this.clock = clock;
    }

    public void scheduledSweep() {
        sweepExpired(clock.instant());
    }

    public int sweepExpired(Instant now) {
        int total = 0;
        for (RecipeCommandProposal pending :
                proposalRepository.listExpiredPending(now, properties.getRule().getProposalSweepBatchSize())) {
            if (proposalRepository.expirePending(pending.id(), now) == 1) {
                proposalService.publishProposalUpdated(
                        new RecipeCommandProposal(
                                pending.id(),
                                pending.batchRunId(),
                                pending.recipeRuleId(),
                                pending.phaseId(),
                                pending.siteId(),
                                pending.lineId(),
                                pending.tagCode(),
                                pending.proposedValue(),
                                pending.reason(),
                                pending.triggerVector(),
                                com.factory.central.recipe.domain.ProposalStatus.EXPIRED,
                                pending.createdAt(),
                                pending.expiresAt(),
                                null,
                                null,
                                now,
                                null));
                total++;
            }
        }
        return total;
    }
}