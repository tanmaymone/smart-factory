package com.factory.central.recipe.service;

import com.factory.central.command.CommandAuditLog;
import com.factory.central.command.CommandAuditLogRepository;
import com.factory.central.command.CommandOriginType;
import com.factory.central.recipe.RecipeProperties;
import com.factory.central.recipe.domain.BatchRun;
import com.factory.central.recipe.domain.BatchRunStatus;
import com.factory.central.recipe.domain.RecipeErrorCode;
import com.factory.central.recipe.domain.RecipeException;
import com.factory.central.recipe.persistence.BatchRunJdbcRepository;
import com.factory.central.cache.EdgeHealthCache;
import com.factory.central.cache.EdgeHealthEvaluator;
import com.factory.central.cache.EdgeHealthStatus;
import com.factory.central.cache.EdgeHealthView;
import com.factory.central.cache.StalenessProperties;
import com.factory.central.recipe.domain.Recipe;
import com.factory.central.recipe.domain.RecipeVersion;
import com.factory.central.recipe.domain.RecipeVersionStatus;
import com.factory.central.recipe.persistence.RecipeJdbcRepository;
import com.factory.central.recipe.web.dto.AutomationDtos.AutoControlBlocker;
import com.factory.central.recipe.web.dto.AutomationDtos.AutoControlReadinessResponse;
import com.factory.central.recipe.web.dto.AutomationDtos.BatchAutomationStatusResponse;
import com.factory.central.recipe.web.dto.AutomationDtos.BatchAutomationToggleRequest;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Service
public class BatchAutomationService {

    private final BatchRunJdbcRepository batchRepository;
    private final AutomationPolicyService automationPolicyService;
    private final AutoCommandCircuitBreaker circuitBreaker;
    private final CommandAuditLogRepository auditRepository;
    private final RecipeProperties properties;
    private final RecipeJdbcRepository recipeRepository;
    private final EdgeHealthCache edgeHealthCache;
    private final StalenessProperties stalenessProperties;
    private final Clock clock;

    public BatchAutomationService(
            BatchRunJdbcRepository batchRepository,
            AutomationPolicyService automationPolicyService,
            AutoCommandCircuitBreaker circuitBreaker,
            CommandAuditLogRepository auditRepository,
            RecipeProperties properties,
            RecipeJdbcRepository recipeRepository,
            EdgeHealthCache edgeHealthCache,
            StalenessProperties stalenessProperties,
            Clock clock) {
        this.batchRepository = batchRepository;
        this.automationPolicyService = automationPolicyService;
        this.circuitBreaker = circuitBreaker;
        this.auditRepository = auditRepository;
        this.properties = properties;
        this.recipeRepository = recipeRepository;
        this.edgeHealthCache = edgeHealthCache;
        this.stalenessProperties = stalenessProperties;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public BatchAutomationStatusResponse status(UUID batchId) {
        BatchRun batch = requireBatch(batchId);
        boolean global = properties.isAutoCommandEnabled();
        boolean line = automationPolicyService.isLineAutoEnabled(batch.siteId(), batch.lineId());
        int threshold = properties.getRule().getCircuitBreakerThreshold();
        boolean circuitOpen = batch.autoCircuitOpen() || circuitBreaker.isOpen(batchId);
        int failures = circuitBreaker.consecutiveFailures(batchId);
        boolean effective = global && line && batch.autoCommandEnabled() && !circuitOpen;
        return new BatchAutomationStatusResponse(
                batch.id(),
                batch.siteId(),
                batch.lineId(),
                global,
                line,
                batch.autoCommandEnabled(),
                circuitOpen,
                failures,
                threshold,
                effective);
    }

    @Transactional(readOnly = true)
    public AutoControlReadinessResponse readiness(UUID batchId) {
        BatchRun batch = requireBatch(batchId);
        boolean global = properties.isAutoCommandEnabled();
        boolean line = automationPolicyService.isLineAutoEnabled(batch.siteId(), batch.lineId());
        int threshold = properties.getRule().getCircuitBreakerThreshold();
        boolean circuitOpen = batch.autoCircuitOpen() || circuitBreaker.isOpen(batchId);
        int failures = circuitBreaker.consecutiveFailures(batchId);
        RecipeVersion version = recipeRepository
                .findVersion(batch.recipeVersionId())
                .orElseThrow(() -> notFound("Recipe version not found"));
        Recipe recipe = recipeRepository
                .findRecipe(version.recipeId())
                .orElseThrow(() -> notFound("Recipe not found"));
        Instant now = clock.instant();
        EdgeHealthView edge = edgeHealthCache
                .get(batch.siteId())
                .map(s -> EdgeHealthEvaluator.evaluateSite(s, now, stalenessProperties))
                .orElse(EdgeHealthEvaluator.unknownView(batch.siteId(), now));
        String edgeStatus =
                edge == null || edge.status() == null ? EdgeHealthStatus.UNKNOWN.name() : edge.status().name();
        boolean versionApproved = version.status() == RecipeVersionStatus.APPROVED;
        java.util.ArrayList<AutoControlBlocker> blockers = new java.util.ArrayList<>();
        if (!global) {
            blockers.add(new AutoControlBlocker("GLOBAL_DISABLED", "Disabled at server level"));
        }
        if (!line) {
            blockers.add(new AutoControlBlocker("LINE_DISABLED", "Disabled at line level"));
        }
        if (!versionApproved) {
            blockers.add(new AutoControlBlocker("VERSION_NOT_APPROVED", "Waiting for second-person approval"));
        }
        if (edge == null || edge.status() != EdgeHealthStatus.ONLINE) {
            blockers.add(new AutoControlBlocker("EDGE_OFFLINE", "Plant edge is offline"));
        }
        if (circuitOpen) {
            blockers.add(new AutoControlBlocker("CIRCUIT_OPEN", "Paused after 3 failed writes — click Resume"));
        }
        boolean ready = global && line && versionApproved && edge != null && edge.status() == EdgeHealthStatus.ONLINE && !circuitOpen;
        return new AutoControlReadinessResponse(
                batch.id(),
                global,
                line,
                batch.autoCommandEnabled(),
                batch.autoCommandArmedAt(),
                batch.autoCommandArmEpoch(),
                circuitOpen,
                failures,
                threshold,
                version.status().name(),
                recipe.ownerActorId(),
                version.approvedBy(),
                edgeStatus,
                ready,
                blockers);
    }

    @Transactional
    public BatchAutomationStatusResponse update(UUID batchId, BatchAutomationToggleRequest request) {
        BatchRun locked =
                batchRepository.lockBatchForUpdate(batchId).orElseThrow(() -> notFound("Batch not found"));
        if (locked.status() != BatchRunStatus.PLANNED
                && locked.status() != BatchRunStatus.RUNNING
                && locked.status() != BatchRunStatus.PAUSED) {
            throw conflict("Batch state does not allow automation changes");
        }
        if (Boolean.TRUE.equals(request.autoCommandEnabled())) {
            if (!properties.isAutoCommandEnabled()
                    || !automationPolicyService.isLineAutoEnabled(locked.siteId(), locked.lineId())) {
                throw new RecipeException(
                        RecipeErrorCode.AUTO_COMMAND_NOT_ALLOWED,
                        "Auto command not allowed",
                        HttpStatus.CONFLICT);
            }
        }
        Instant now = clock.instant().truncatedTo(ChronoUnit.MICROS);
        if (Boolean.TRUE.equals(request.autoCommandEnabled())) {
            Instant prevArmed = locked.autoCommandArmedAt();
            Instant maxCmd = maxRecipeAutoCreatedAt(batchId);
            Instant newArmed = max(
                    now,
                    prevArmed == null ? Instant.EPOCH : prevArmed.plus(1, ChronoUnit.MICROS),
                    maxCmd == null ? Instant.EPOCH : maxCmd.plus(1, ChronoUnit.MICROS));
            var armed = batchRepository.armAutoCommand(batchId, newArmed);
            if (armed.isEmpty()) {
                throw conflict("Unable to arm batch automation");
            }
            afterCommit(() -> circuitBreaker.armBatch(batchId, armed.get().armEpoch(), armed.get().armedAt()));
        } else {
            batchRepository.disarmAutoCommand(batchId);
        }
        return status(batchId);
    }

    private Instant maxRecipeAutoCreatedAt(UUID batchId) {
        List<CommandAuditLog> rows = auditRepository.findFiltered(
                null,
                null,
                null,
                null,
                CommandOriginType.RECIPE_AUTO,
                batchId,
                null,
                Instant.EPOCH,
                Instant.now().plusSeconds(60),
                PageRequest.of(0, 1));
        return rows.isEmpty() ? null : rows.getFirst().getCreatedAt();
    }

    private static Instant max(Instant... values) {
        Instant best = Instant.EPOCH;
        for (Instant v : values) {
            if (v != null && v.isAfter(best)) {
                best = v;
            }
        }
        return best;
    }

    private BatchRun requireBatch(UUID batchId) {
        return batchRepository
                .findById(batchId)
                .orElseThrow(() -> notFound("Batch not found"));
    }

    private static void afterCommit(Runnable task) {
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

    private static RecipeException notFound(String message) {
        return new RecipeException(RecipeErrorCode.BATCH_RUN_NOT_FOUND, message, HttpStatus.NOT_FOUND);
    }

    private static RecipeException conflict(String message) {
        return new RecipeException(RecipeErrorCode.INVALID_BATCH_STATE_TRANSITION, message, HttpStatus.CONFLICT);
    }
}