package com.factory.central.recipe.service;

import com.factory.central.recipe.BatchPhaseLifecycleEvent;
import com.factory.central.recipe.BatchPhaseLifecycleEvent.TriggerKind;
import com.factory.central.recipe.RecipeIdGenerator;
import com.factory.central.recipe.RecipeProperties;
import com.factory.central.recipe.domain.BatchPhaseHistoryEntry;
import com.factory.central.recipe.domain.BatchRun;
import com.factory.central.recipe.domain.BatchRunStatus;
import com.factory.central.recipe.domain.PhaseTransitionSource;
import com.factory.central.recipe.domain.Recipe;
import com.factory.central.recipe.domain.RecipeErrorCode;
import com.factory.central.recipe.domain.RecipeErrorResponse;
import com.factory.central.recipe.domain.RecipeException;
import com.factory.central.recipe.domain.RecipePhase;
import com.factory.central.recipe.domain.RecipeVersion;
import com.factory.central.recipe.domain.RecipeVersionStatus;
import com.factory.central.recipe.domain.TargetSetpoint;
import com.factory.central.recipe.persistence.BatchRunJdbcRepository;
import com.factory.central.recipe.persistence.RecipeJdbcRepository;
import com.factory.central.recipe.signal.BatchSignalEngine;
import com.factory.central.recipe.web.dto.BatchRunDtos;
import com.factory.central.recipe.web.dto.BatchRunDtos.BatchPhaseHistoryResponse;
import com.factory.central.recipe.web.dto.BatchRunDtos.BatchPhaseSummaryDto;
import com.factory.central.recipe.web.dto.BatchRunDtos.BatchRunPageResponse;
import com.factory.central.recipe.web.dto.BatchRunDtos.BatchRunResponse;
import com.factory.central.registry.RegistryLivenessService;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Service
public class BatchRunService {

    private static final int BATCH_CONTEXT_MAX_BYTES = 32_768;

    private final BatchRunJdbcRepository batchRepository;
    private final RecipeJdbcRepository recipeRepository;
    private final RegistryLivenessService livenessService;
    private final RecipeIdGenerator idGenerator;
    private final RecipeProperties properties;
    private final ObjectMapper objectMapper;
    private final BatchSignalEngine batchSignalEngine;
    private final RecipeProposalService proposalService;
    private final Clock clock;
    private final ApplicationEventPublisher eventPublisher;

    public BatchRunService(
            BatchRunJdbcRepository batchRepository,
            RecipeJdbcRepository recipeRepository,
            RegistryLivenessService livenessService,
            RecipeIdGenerator idGenerator,
            RecipeProperties properties,
            ObjectMapper objectMapper,
            BatchSignalEngine batchSignalEngine,
            RecipeProposalService proposalService,
            Clock clock,
            ApplicationEventPublisher eventPublisher) {
        this.batchRepository = batchRepository;
        this.recipeRepository = recipeRepository;
        this.livenessService = livenessService;
        this.idGenerator = idGenerator;
        this.properties = properties;
        this.objectMapper = objectMapper;
        this.batchSignalEngine = batchSignalEngine;
        this.proposalService = proposalService;
        this.clock = clock;
        this.eventPublisher = eventPublisher;
    }

    @Transactional(readOnly = true)
    public BatchRunPageResponse list(
            String siteId, String lineId, String status, UUID recipeVersionId, Integer page, Integer size) {
        int pageNum = page == null || page < 0 ? 0 : page;
        int pageSize = normalizePageSize(size);
        long total = batchRepository.count(siteId, lineId, status, recipeVersionId);
        List<BatchRunResponse> items = batchRepository.list(siteId, lineId, status, recipeVersionId, pageNum, pageSize)
                .stream()
                .map(this::toResponse)
                .toList();
        int totalPages = pageSize == 0 ? 0 : (int) Math.ceil((double) total / pageSize);
        return new BatchRunPageResponse(items, pageNum, pageSize, total, totalPages);
    }

    @Transactional(readOnly = true)
    public BatchRunResponse get(UUID batchId) {
        return toResponse(requireBatch(batchId));
    }

    @Transactional
    public BatchRunResponse create(BatchRunDtos.BatchCreateRequest request, String actorId) {
        RecipeVersion version = lockApprovedVersion(request.recipeVersionId());
        Recipe recipe = requireRecipe(version.recipeId());
        if (!recipe.siteId().equals(request.siteId().trim()) || !recipe.lineId().equals(request.lineId().trim())) {
            throw unprocessable(RecipeErrorCode.RECIPE_LINE_MISMATCH, "Recipe version line mismatch");
        }
        validateBatchContext(request.batchContext());
        List<RecipePhase> phases = recipeRepository.listPhases(version.id());
        UUID firstPhaseId = phases.isEmpty() ? null : phases.getFirst().id();
        Instant now = clock.instant();
        boolean startNow = request.startImmediately();
        BatchRunStatus status = startNow ? BatchRunStatus.RUNNING : BatchRunStatus.PLANNED;
        if (startNow) {
            assertCanStart(request.siteId().trim(), request.lineId().trim(), version, phases, null);
        }
        BatchRun batch = new BatchRun(
                idGenerator.newId(),
                request.siteId().trim(),
                request.lineId().trim(),
                version.id(),
                request.batchCode().trim(),
                status,
                startNow ? firstPhaseId : null,
                false,
                null,
                0L,
                false,
                request.batchContext() == null ? Map.of() : request.batchContext(),
                actorId,
                now,
                startNow ? actorId : null,
                startNow ? now : null,
                null,
                null,
                request.notes());
        try {
            batchRepository.insert(batch);
        } catch (DataIntegrityViolationException ex) {
            throw mapBatchConflict(ex);
        }
        if (startNow && firstPhaseId != null) {
            appendHistory(batch.id(), null, firstPhaseId, actorId, now);
        }
        scheduleSignalReconcile(batch.siteId(), batch.lineId(), startNow);
        return get(batch.id());
    }

    @Transactional
    public BatchRunResponse start(UUID batchId, String actorId) {
        BatchRun batch = lockBatch(batchId);
        if (batch.status() != BatchRunStatus.PLANNED) {
            throw conflict(RecipeErrorCode.INVALID_BATCH_STATE_TRANSITION, "Batch must be PLANNED to start");
        }
        RecipeVersion version = lockApprovedVersion(batch.recipeVersionId());
        List<RecipePhase> phases = recipeRepository.listPhases(version.id());
        assertCanStart(batch.siteId(), batch.lineId(), version, phases, batch.id());
        UUID firstPhase = phases.getFirst().id();
        Instant now = clock.instant();
        BatchRun running = copyBatch(
                batch, BatchRunStatus.RUNNING, firstPhase, actorId, now, null, batch.notes());
        batchRepository.update(running);
        appendHistory(batch.id(), null, firstPhase, actorId, now);
        scheduleSignalReconcile(batch.siteId(), batch.lineId(), true);
        return get(batch.id());
    }

    @Transactional
    public BatchRunResponse pause(UUID batchId, BatchRunDtos.BatchLifecycleNoteRequest request) {
        BatchRun batch = lockBatch(batchId);
        if (batch.status() != BatchRunStatus.RUNNING) {
            throw conflict(RecipeErrorCode.INVALID_BATCH_STATE_TRANSITION, "Batch must be RUNNING to pause");
        }
        batchRepository.update(copyBatch(
                batch, BatchRunStatus.PAUSED, batch.currentPhaseId(), batch.startedBy(), batch.startedAt(), null, request.notes()));
        scheduleSignalReconcile(batch.siteId(), batch.lineId(), false);
        return get(batch.id());
    }

    @Transactional
    public BatchRunResponse resume(UUID batchId, BatchRunDtos.BatchLifecycleNoteRequest request) {
        BatchRun batch = lockBatch(batchId);
        if (batch.status() != BatchRunStatus.PAUSED) {
            throw conflict(RecipeErrorCode.INVALID_BATCH_STATE_TRANSITION, "Batch must be PAUSED to resume");
        }
        RecipeVersion version = lockApprovedVersion(batch.recipeVersionId());
        List<RecipePhase> phases = recipeRepository.listPhases(version.id());
        assertLiveness(batch.siteId(), batch.lineId(), phases);
        batchRepository.update(copyBatch(
                batch,
                BatchRunStatus.RUNNING,
                batch.currentPhaseId(),
                batch.startedBy(),
                batch.startedAt(),
                null,
                request.notes() == null ? batch.notes() : request.notes()));
        scheduleSignalReconcile(batch.siteId(), batch.lineId(), true);
        return get(batch.id());
    }

    @Transactional
    public BatchRunResponse complete(UUID batchId, BatchRunDtos.BatchCompleteRequest request, String actorId) {
        BatchRun batch = lockBatch(batchId);
        if (batch.status() != BatchRunStatus.RUNNING && batch.status() != BatchRunStatus.PAUSED) {
            throw conflict(RecipeErrorCode.INVALID_BATCH_STATE_TRANSITION, "Batch must be RUNNING or PAUSED to complete");
        }
        Instant ended = clock.instant();
        batchRepository.update(copyBatch(
                batch,
                BatchRunStatus.COMPLETED,
                batch.currentPhaseId(),
                batch.startedBy(),
                batch.startedAt(),
                ended,
                request.notes(),
                request.outcomeGrade()));
        proposalService.expirePendingForBatch(batchId);
        scheduleSignalReconcile(batch.siteId(), batch.lineId(), false);
        publishLifecycleEvent(batch, batch.currentPhaseId(), null, ended, TriggerKind.BATCH_COMPLETED);
        return get(batch.id());
    }

    @Transactional
    public BatchRunResponse abort(UUID batchId, BatchRunDtos.BatchLifecycleNoteRequest request) {
        BatchRun batch = lockBatch(batchId);
        if (batch.status() == BatchRunStatus.COMPLETED || batch.status() == BatchRunStatus.ABORTED) {
            throw conflict(RecipeErrorCode.INVALID_BATCH_STATE_TRANSITION, "Batch already ended");
        }
        Instant ended = clock.instant();
        BatchRunStatus next = batch.status() == BatchRunStatus.PLANNED ? BatchRunStatus.ABORTED : BatchRunStatus.ABORTED;
        batchRepository.update(copyBatch(
                batch,
                next,
                batch.currentPhaseId(),
                batch.status() == BatchRunStatus.PLANNED ? null : batch.startedBy(),
                batch.startedAt(),
                ended,
                request.notes()));
        proposalService.expirePendingForBatch(batchId);
        scheduleSignalReconcile(batch.siteId(), batch.lineId(), false);
        publishLifecycleEvent(batch, batch.currentPhaseId(), null, ended, TriggerKind.BATCH_ABORTED);
        return get(batch.id());
    }

    @Transactional
    public BatchRunResponse transitionPhase(UUID batchId, BatchRunDtos.BatchPhaseTransitionRequest request, String actorId) {
        BatchRun batch = lockBatch(batchId);
        if (batch.status() != BatchRunStatus.RUNNING) {
            throw conflict(RecipeErrorCode.INVALID_BATCH_STATE_TRANSITION, "Phase transition requires RUNNING batch");
        }
        if (request.toPhaseId().equals(batch.currentPhaseId())) {
            throw unprocessable(RecipeErrorCode.INVALID_PHASE_TRANSITION, "Target phase equals current phase");
        }
        RecipePhase target = recipeRepository
                .findPhase(request.toPhaseId())
                .filter(p -> p.recipeVersionId().equals(batch.recipeVersionId()))
                .orElseThrow(() -> unprocessable(RecipeErrorCode.INVALID_PHASE_TRANSITION, "Target phase invalid"));
        Instant now = clock.instant();
        UUID completedPhaseId = batch.currentPhaseId();
        batchRepository.update(copyBatch(
                batch, BatchRunStatus.RUNNING, target.id(), batch.startedBy(), batch.startedAt(), null, batch.notes()));
        appendHistory(batch.id(), batch.currentPhaseId(), target.id(), actorId, now);
        proposalService.expirePendingForBatch(batchId);
        scheduleSignalReconcile(batch.siteId(), batch.lineId(), false);
        publishLifecycleEvent(batch, completedPhaseId, target.id(), now, TriggerKind.PHASE_TRANSITION);
        return get(batch.id());
    }

    private void publishLifecycleEvent(
            BatchRun batch, UUID completedPhaseId, UUID enteredPhaseId, Instant occurredAt, TriggerKind kind) {
        if (completedPhaseId == null) {
            return;
        }
        BatchPhaseLifecycleEvent event = new BatchPhaseLifecycleEvent(
                batch.id(),
                batch.siteId(),
                batch.lineId(),
                batch.recipeVersionId(),
                completedPhaseId,
                enteredPhaseId,
                occurredAt,
                kind);
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    eventPublisher.publishEvent(event);
                }
            });
        } else {
            eventPublisher.publishEvent(event);
        }
    }

    private void scheduleSignalReconcile(String siteId, String lineId, boolean forceResetWindows) {
        long seq = batchSignalEngine.nextLifecycleSeq();
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    batchSignalEngine.reconcileLine(siteId, lineId, seq, forceResetWindows);
                }
            });
        } else {
            batchSignalEngine.reconcileLine(siteId, lineId, seq, forceResetWindows);
        }
    }

    @Transactional(readOnly = true)
    public List<BatchPhaseHistoryResponse> phaseHistory(UUID batchId) {
        requireBatch(batchId);
        return batchRepository.listPhaseHistory(batchId).stream().map(this::toHistoryResponse).toList();
    }

    private BatchPhaseHistoryResponse toHistoryResponse(BatchPhaseHistoryEntry entry) {
        String fromCode = entry.fromPhaseId() == null
                ? null
                : recipeRepository.findPhase(entry.fromPhaseId()).map(RecipePhase::phaseCode).orElse(null);
        String toCode = recipeRepository.findPhase(entry.toPhaseId()).map(RecipePhase::phaseCode).orElse(null);
        return new BatchPhaseHistoryResponse(
                entry.id(),
                entry.batchRunId(),
                entry.fromPhaseId(),
                fromCode,
                entry.toPhaseId(),
                toCode,
                entry.transitionSource(),
                entry.actorOrRuleId(),
                entry.transitionedAt());
    }

    private void appendHistory(UUID batchId, UUID fromPhaseId, UUID toPhaseId, String actorId, Instant at) {
        batchRepository.appendPhaseHistory(new BatchPhaseHistoryEntry(
                idGenerator.newId(), batchId, fromPhaseId, toPhaseId, PhaseTransitionSource.MANUAL, actorId, at));
    }

    private RecipeVersion lockApprovedVersion(UUID versionId) {
        RecipeVersion version = recipeRepository
                .lockVersionForShare(versionId)
                .orElseThrow(() -> notFound(RecipeErrorCode.RECIPE_VERSION_NOT_FOUND, "Recipe version not found"));
        if (version.status() != RecipeVersionStatus.APPROVED) {
            throw unprocessable(RecipeErrorCode.RECIPE_VERSION_NOT_APPROVED, "Batch requires APPROVED recipe version");
        }
        return version;
    }

    private void assertCanStart(
            String siteId, String lineId, RecipeVersion version, List<RecipePhase> phases, UUID excludeBatchId) {
        if (phases.isEmpty()) {
            throw unprocessable(RecipeErrorCode.RECIPE_VERSION_NO_PHASES, "Approved version has no phases");
        }
        assertLiveness(siteId, lineId, phases);
        if (batchRepository.hasActiveBatch(siteId, lineId, excludeBatchId)) {
            throw conflict(RecipeErrorCode.ACTIVE_BATCH_ALREADY_EXISTS, "Active batch already exists on line");
        }
    }

    private void assertLiveness(String siteId, String lineId, List<RecipePhase> phases) {
        if (!livenessService.isLineLive(siteId, lineId)) {
            throw unprocessable(RecipeErrorCode.LINE_NOT_ACTIVE, "Line is not ACTIVE");
        }
        Set<String> tagCodes = new HashSet<>();
        for (RecipePhase phase : phases) {
            if (phase.allowedManipulatedTags() != null) {
                tagCodes.addAll(phase.allowedManipulatedTags());
            }
            for (TargetSetpoint setpoint : phase.targetSetpoints()) {
                tagCodes.add(setpoint.tagCode());
            }
        }
        List<RecipeErrorResponse.FieldErrorDetail> fields = new ArrayList<>();
        for (String tagCode : tagCodes) {
            if (!livenessService.isLive(siteId, lineId, tagCode)) {
                fields.add(new RecipeErrorResponse.FieldErrorDetail("tagCode", tagCode + " is not ACTIVE"));
            }
        }
        if (!fields.isEmpty()) {
            throw new RecipeException(
                    RecipeErrorCode.TAG_NOT_ACTIVE, "One or more tags are not ACTIVE", HttpStatus.UNPROCESSABLE_ENTITY, fields);
        }
    }

    private BatchRun lockBatch(UUID batchId) {
        return batchRepository
                .lockBatchForUpdate(batchId)
                .orElseThrow(() -> notFound(RecipeErrorCode.BATCH_RUN_NOT_FOUND, "Batch run not found"));
    }

    private BatchRun requireBatch(UUID batchId) {
        return batchRepository
                .findById(batchId)
                .orElseThrow(() -> notFound(RecipeErrorCode.BATCH_RUN_NOT_FOUND, "Batch run not found"));
    }

    private Recipe requireRecipe(UUID recipeId) {
        return recipeRepository
                .findRecipe(recipeId)
                .orElseThrow(() -> notFound(RecipeErrorCode.RECIPE_NOT_FOUND, "Recipe not found"));
    }

    private BatchRunResponse toResponse(BatchRun batch) {
        RecipeVersion version = recipeRepository.findVersion(batch.recipeVersionId()).orElse(null);
        Recipe recipe = version == null ? null : recipeRepository.findRecipe(version.recipeId()).orElse(null);
        BatchPhaseSummaryDto current = null;
        if (batch.currentPhaseId() != null) {
            current = recipeRepository
                    .findPhase(batch.currentPhaseId())
                    .map(p -> new BatchPhaseSummaryDto(p.id(), p.sequenceOrder(), p.phaseCode(), p.name()))
                    .orElse(null);
        }
        return new BatchRunResponse(
                batch.id(),
                batch.siteId(),
                batch.lineId(),
                batch.recipeVersionId(),
                recipe == null ? null : recipe.code(),
                version == null ? 0 : version.versionNumber(),
                batch.batchCode(),
                batch.status(),
                batch.currentPhaseId(),
                current,
                batch.autoCommandEnabled(),
                batch.batchContext(),
                batch.createdBy(),
                batch.createdAt(),
                batch.startedBy(),
                batch.startedAt(),
                batch.endedAt(),
                batch.outcomeGrade(),
                batch.notes());
    }

    private BatchRun copyBatch(
            BatchRun batch,
            BatchRunStatus status,
            UUID currentPhaseId,
            String startedBy,
            Instant startedAt,
            Instant endedAt,
            String notes) {
        return copyBatch(batch, status, currentPhaseId, startedBy, startedAt, endedAt, notes, batch.outcomeGrade());
    }

    private BatchRun copyBatch(
            BatchRun batch,
            BatchRunStatus status,
            UUID currentPhaseId,
            String startedBy,
            Instant startedAt,
            Instant endedAt,
            String notes,
            String outcomeGrade) {
        return new BatchRun(
                batch.id(),
                batch.siteId(),
                batch.lineId(),
                batch.recipeVersionId(),
                batch.batchCode(),
                status,
                currentPhaseId,
                batch.autoCommandEnabled(),
                batch.autoCommandArmedAt(),
                batch.autoCommandArmEpoch(),
                batch.autoCircuitOpen(),
                batch.batchContext(),
                batch.createdBy(),
                batch.createdAt(),
                startedBy,
                startedAt,
                endedAt,
                outcomeGrade,
                notes);
    }

    private void validateBatchContext(Map<String, Object> context) {
        if (context == null) {
            return;
        }
        try {
            byte[] bytes = objectMapper.writeValueAsBytes(context);
            if (bytes.length > BATCH_CONTEXT_MAX_BYTES) {
                throw new RecipeException(
                        RecipeErrorCode.VALIDATION_FAILED, "batchContext exceeds 32KB", HttpStatus.BAD_REQUEST);
            }
        } catch (RecipeException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new RecipeException(RecipeErrorCode.VALIDATION_FAILED, "batchContext must be a JSON object", HttpStatus.BAD_REQUEST);
        }
    }

    private int normalizePageSize(Integer size) {
        int max = properties.getBatch().getMaxPageSize();
        int fallback = properties.getBatch().getDefaultPageSize();
        if (size == null || size < 1) {
            return fallback;
        }
        return Math.min(size, max);
    }

    private static RecipeException mapBatchConflict(DataIntegrityViolationException ex) {
        String msg = ex.getMostSpecificCause().getMessage();
        if (msg != null && msg.toLowerCase().contains("uq_batch_run_active_per_line")) {
            return conflict(RecipeErrorCode.ACTIVE_BATCH_ALREADY_EXISTS, "Active batch already exists on line");
        }
        if (msg != null && msg.contains("uq_batch_run_site_line_code")) {
            return conflict(RecipeErrorCode.BATCH_CODE_EXISTS, "Batch code already exists on line");
        }
        throw ex;
    }

    private static RecipeException notFound(String code, String message) {
        return new RecipeException(code, message, HttpStatus.NOT_FOUND);
    }

    private static RecipeException conflict(String code, String message) {
        return new RecipeException(code, message, HttpStatus.CONFLICT);
    }

    private static RecipeException unprocessable(String code, String message) {
        return new RecipeException(code, message, HttpStatus.UNPROCESSABLE_ENTITY);
    }
}