package com.factory.central.batchai.service;

import com.factory.central.batchai.BatchAiIdGenerator;
import com.factory.central.batchai.BatchAiIdGenerator;
import com.factory.central.batchai.BatchAiProperties;
import com.factory.central.batchai.domain.BatchAiErrorCode;
import com.factory.central.batchai.domain.BatchAiException;
import com.factory.central.batchai.domain.SuggestionGuardrailStatus;
import com.factory.central.batchai.domain.SuggestionStatus;
import com.factory.central.batchai.llm.BatchSuggestionModelClient.ModelSuggestionOutput;
import com.factory.central.batchai.persistence.AiBatchSuggestionJdbcRepository;
import com.factory.central.batchai.persistence.AiBatchSuggestionRow;
import com.factory.central.batchai.persistence.BatchSuggestionJsonMapper;
import com.factory.central.batchai.service.BatchSuggestionSafetyPreFilter.FilterResult;
import com.factory.central.recipe.BatchLifecycleSnapshot;
import com.factory.central.recipe.BatchProfileReadPort;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class BatchSuggestionPersistenceService {

    private final AiBatchSuggestionJdbcRepository repository;
    private final BatchProfileReadPort batchProfileReadPort;
    private final BatchSuggestionJsonMapper jsonMapper;
    private final BatchAiProperties properties;
    private final BatchAiIdGenerator idGenerator;

    public BatchSuggestionPersistenceService(
            AiBatchSuggestionJdbcRepository repository,
            BatchProfileReadPort batchProfileReadPort,
            BatchSuggestionJsonMapper jsonMapper,
            BatchAiProperties properties,
            BatchAiIdGenerator idGenerator) {
        this.repository = repository;
        this.batchProfileReadPort = batchProfileReadPort;
        this.jsonMapper = jsonMapper;
        this.properties = properties;
        this.idGenerator = idGenerator;
    }

    @Transactional
    public AiBatchSuggestionRow insert(
            AssembledBatchContext context,
            String modelId,
            String promptVersion,
            ModelSuggestionOutput modelOutput,
            FilterResult filterResult) {
        BatchLifecycleSnapshot lifecycle = batchProfileReadPort
                .lockBatchRunForShareAndReadLifecycle(context.batchRunId())
                .orElseThrow(() -> new BatchAiException(
                        BatchAiErrorCode.BATCH_NOT_FOUND, "Batch not found", HttpStatus.NOT_FOUND));
        if (!"RUNNING".equals(lifecycle.status()) && !"PAUSED".equals(lifecycle.status())) {
            throw new BatchAiException(
                    BatchAiErrorCode.BATCH_NOT_ACTIVE_FOR_AI,
                    "Batch is not active for AI suggestions",
                    HttpStatus.CONFLICT);
        }
        if (!lifecycle.currentPhaseId().equals(context.phaseId())) {
            throw new BatchAiException(
                    BatchAiErrorCode.BATCH_PHASE_CHANGED,
                    "Batch phase changed during AI generation",
                    HttpStatus.CONFLICT);
        }
        Instant createdAt = context.assembledAt();
        Instant expiresAt = createdAt.plus(properties.getSuggestions().getTtlSeconds(), ChronoUnit.SECONDS);
        AiBatchSuggestionRow row = new AiBatchSuggestionRow(
                idGenerator.newId(),
                context.batchRunId(),
                context.phaseId(),
                context.siteId(),
                context.lineId(),
                context.triggerType(),
                modelId,
                promptVersion,
                context.diagnosticOnly(),
                jsonMapper.writeContextSnapshot(context.contextSnapshot()),
                modelOutput.summaryText(),
                modelOutput.confidenceScore(),
                jsonMapper.writeEvidenceCited(modelOutput.evidenceCited()),
                jsonMapper.writeProposedActions(filterResult.actions()),
                filterResult.guardrailStatus(),
                SuggestionStatus.PENDING,
                expiresAt,
                createdAt,
                null,
                null,
                null,
                null,
                null);
        repository.insert(row);
        return row;
    }
}