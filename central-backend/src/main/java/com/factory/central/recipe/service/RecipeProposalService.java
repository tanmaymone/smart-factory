package com.factory.central.recipe.service;

import com.factory.central.recipe.RecipeIdGenerator;
import com.factory.central.recipe.RecipeProperties;
import com.factory.central.recipe.domain.ProposalStatus;
import com.factory.central.recipe.domain.RecipeCommandProposal;
import com.factory.central.recipe.domain.RecipeErrorCode;
import com.factory.central.recipe.domain.RecipeException;
import com.factory.central.recipe.domain.RecipeRule;
import com.factory.central.recipe.domain.RuleExecutionOutcome;
import com.factory.central.recipe.persistence.BatchRunJdbcRepository;
import com.factory.central.recipe.persistence.RecipeCommandProposalJdbcRepository;
import com.factory.central.recipe.persistence.RecipeRuleJdbcRepository;
import com.factory.central.recipe.web.dto.RuleExecutionDtos.RecipeCommandProposalResponse;
import com.factory.central.stream.BatchStreamEvent;
import com.factory.central.stream.BatchStreamSink;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.springframework.context.annotation.Lazy;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Service
public class RecipeProposalService {

    private final RecipeCommandProposalJdbcRepository proposalRepository;
    private final BatchRunJdbcRepository batchRepository;
    private final RecipeRuleJdbcRepository ruleRepository;
    private final RecipeJdbcRepositoryFacade recipes;
    private final RecipeIdGenerator idGenerator;
    private final RecipeProperties properties;
    private final BatchStreamSink batchStreamSink;
    private final Clock clock;

    public RecipeProposalService(
            RecipeCommandProposalJdbcRepository proposalRepository,
            BatchRunJdbcRepository batchRepository,
            RecipeRuleJdbcRepository ruleRepository,
            RecipeJdbcRepositoryFacade recipes,
            RecipeIdGenerator idGenerator,
            RecipeProperties properties,
            @Lazy BatchStreamSink batchStreamSink,
            Clock clock) {
        this.proposalRepository = proposalRepository;
        this.batchRepository = batchRepository;
        this.ruleRepository = ruleRepository;
        this.recipes = recipes;
        this.idGenerator = idGenerator;
        this.properties = properties;
        this.batchStreamSink = batchStreamSink;
        this.clock = clock;
    }

    public record CreateProposalResult(Optional<UUID> proposalId, RuleExecutionOutcome outcome) {}

    @Transactional
    public CreateProposalResult createOrDedupe(
            UUID batchRunId,
            RecipeRule rule,
            UUID evaluatedPhaseId,
            String siteId,
            String lineId,
            String tagCode,
            String proposedValue,
            String reason,
            Map<String, Object> triggerVector) {
        var share = batchRepository.findShareState(batchRunId);
        if (share.isEmpty()
                || !"RUNNING".equals(share.get().status())
                || !Objects.equals(share.get().currentPhaseId(), evaluatedPhaseId)) {
            return new CreateProposalResult(Optional.empty(), RuleExecutionOutcome.BLOCKED_SIGNAL_INVALID);
        }
        Instant now = clock.instant();
        int ttl = rule.action().proposalTtlSeconds() == null
                ? properties.getRule().getDefaultProposalTtlSeconds()
                : rule.action().proposalTtlSeconds();
        Instant expiresAt = now.plusSeconds(ttl);
        RecipeCommandProposal proposal = new RecipeCommandProposal(
                idGenerator.newId(),
                batchRunId,
                rule.id(),
                evaluatedPhaseId,
                siteId,
                lineId,
                tagCode,
                proposedValue,
                reason,
                triggerVector,
                ProposalStatus.PENDING,
                now,
                expiresAt,
                null,
                null,
                null,
                null);
        Optional<UUID> inserted = proposalRepository.insertPendingOrEmpty(proposal);
        if (inserted.isPresent()) {
            afterCommitPublishCreated(inserted.get(), rule, proposal, expiresAt);
            return new CreateProposalResult(inserted, RuleExecutionOutcome.PROPOSAL_CREATED);
        }
        Optional<UUID> existing = proposalRepository.findPendingId(batchRunId, rule.id());
        return new CreateProposalResult(existing, RuleExecutionOutcome.PROPOSAL_DEDUPLICATED);
    }

    @Transactional
    public void expirePendingForBatch(UUID batchRunId) {
        int updated = proposalRepository.expireAllPendingForBatch(batchRunId);
        if (updated > 0) {
            scheduleExpiredSse(batchRunId);
        }
    }

    @Transactional(readOnly = true)
    public List<RecipeCommandProposalResponse> listProposals(UUID batchId, String status) {
        requireBatch(batchId);
        return proposalRepository.listByBatch(batchId, status).stream().map(this::toResponse).toList();
    }

    @Transactional(readOnly = true)
    public RecipeCommandProposalResponse getProposal(UUID batchId, UUID proposalId) {
        requireBatch(batchId);
        RecipeCommandProposal proposal = proposalRepository
                .findByIdAndBatch(proposalId, batchId)
                .orElseThrow(() -> notFound("Proposal not found"));
        return toResponse(proposal);
    }

    @Transactional
    public RecipeCommandProposalResponse reject(UUID batchId, UUID proposalId, String actorId, String reviewNote) {
        requireBatch(batchId);
        Instant now = clock.instant();
        int updated = proposalRepository.rejectPending(proposalId, batchId, actorId, now, reviewNote);
        if (updated == 1) {
            RecipeCommandProposal proposal =
                    proposalRepository.findByIdAndBatch(proposalId, batchId).orElseThrow();
            afterCommitPublishUpdated(proposal, ProposalStatus.REJECTED.name());
            return toResponse(proposal);
        }
        RecipeCommandProposal current = proposalRepository
                .findByIdAndBatch(proposalId, batchId)
                .orElseThrow(() -> notFound("Proposal not found"));
        if (current.status() == ProposalStatus.PENDING && !current.expiresAt().isAfter(now)) {
            throw conflict(RecipeErrorCode.PROPOSAL_EXPIRED, "Proposal expired");
        }
        throw conflict(RecipeErrorCode.PROPOSAL_NOT_PENDING, "Proposal is not pending");
    }

    public void publishProposalUpdated(RecipeCommandProposal proposal) {
        RecipeRule rule = ruleRepository.findById(proposal.recipeRuleId()).orElse(null);
        afterCommitPublishUpdated(proposal, proposal.status().name());
    }

    private void afterCommitPublishCreated(
            UUID proposalId, RecipeRule rule, RecipeCommandProposal proposal, Instant expiresAt) {
        Runnable task = () -> batchStreamSink.publishBatchEvent(BatchStreamEvent.proposalCreated(
                proposal.siteId(),
                proposal.lineId(),
                proposal.batchRunId(),
                clock.instant(),
                proposalId,
                rule.id(),
                rule.ruleKey(),
                proposal.tagCode(),
                proposal.proposedValue(),
                expiresAt));
        runAfterCommit(task);
    }

    private void afterCommitPublishUpdated(RecipeCommandProposal proposal, String status) {
        RecipeRule rule = ruleRepository.findById(proposal.recipeRuleId()).orElse(null);
        String ruleKey = rule == null ? null : rule.ruleKey();
        Runnable task = () -> batchStreamSink.publishBatchEvent(BatchStreamEvent.proposalUpdated(
                proposal.siteId(),
                proposal.lineId(),
                proposal.batchRunId(),
                clock.instant(),
                proposal.id(),
                proposal.recipeRuleId(),
                ruleKey,
                proposal.tagCode(),
                proposal.proposedValue(),
                status,
                proposal.expiresAt(),
                proposal.commandId(),
                proposal.reviewedBy()));
        runAfterCommit(task);
    }

    private void scheduleExpiredSse(UUID batchRunId) {
        // Individual expiry events emitted by sweeper with full proposal rows.
    }

    private static void runAfterCommit(Runnable task) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    task.run();
                }
            });
        } else {
            task.run();
        }
    }

    private RecipeCommandProposalResponse toResponse(RecipeCommandProposal proposal) {
        String ruleKey = ruleRepository
                .findById(proposal.recipeRuleId())
                .map(RecipeRule::ruleKey)
                .orElse(null);
        String phaseCode = proposal.phaseId() == null
                ? null
                : recipes.findPhaseCode(proposal.phaseId()).orElse(null);
        return new RecipeCommandProposalResponse(
                proposal.id(),
                proposal.batchRunId(),
                proposal.recipeRuleId(),
                ruleKey,
                proposal.phaseId(),
                phaseCode,
                proposal.siteId(),
                proposal.lineId(),
                proposal.tagCode(),
                proposal.proposedValue(),
                proposal.reason(),
                proposal.triggerVector(),
                proposal.status(),
                proposal.createdAt(),
                proposal.expiresAt(),
                proposal.commandId(),
                proposal.reviewedBy(),
                proposal.reviewedAt(),
                proposal.reviewNote());
    }

    private void requireBatch(UUID batchId) {
        if (batchRepository.findById(batchId).isEmpty()) {
            throw notFound("Batch run not found");
        }
    }

    private static RecipeException notFound(String message) {
        return new RecipeException(RecipeErrorCode.PROPOSAL_NOT_FOUND, message, HttpStatus.NOT_FOUND);
    }

    private static RecipeException conflict(String code, String message) {
        return new RecipeException(code, message, HttpStatus.CONFLICT);
    }

    /** Thin facade to avoid circular dependency on full RecipeService. */
    @org.springframework.stereotype.Component
    public static class RecipeJdbcRepositoryFacade {
        private final com.factory.central.recipe.persistence.RecipeJdbcRepository repository;

        public RecipeJdbcRepositoryFacade(com.factory.central.recipe.persistence.RecipeJdbcRepository repository) {
            this.repository = repository;
        }

        public java.util.Optional<String> findPhaseCode(UUID phaseId) {
            return repository.findPhase(phaseId).map(p -> p.phaseCode());
        }
    }
}