package com.factory.central.batchai.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.factory.central.batchai.BatchAiMetrics;
import com.factory.central.batchai.BatchAiProperties;
import com.factory.central.batchai.domain.BatchAiErrorCode;
import com.factory.central.batchai.domain.BatchAiException;
import com.factory.central.batchai.domain.SuggestionTriggerType;
import com.factory.central.batchai.llm.BatchAiCircuitBreaker;
import com.factory.central.batchai.llm.BatchAiCircuitBreaker.Permit;
import com.factory.central.batchai.llm.BatchAiRateLimiter;
import com.factory.central.batchai.llm.BatchSuggestionModelClient;
import com.factory.central.batchai.llm.BatchSuggestionModelClient.ModelSuggestionOutput;
import com.factory.central.batchai.llm.BatchSuggestionOutputParser;
import com.factory.central.batchai.llm.ModelClientException;
import com.factory.central.batchai.persistence.AiBatchSuggestionRow;
import com.factory.central.batchai.service.BatchSuggestionSafetyPreFilter.FilterResult;
import com.factory.central.batchai.web.dto.BatchSuggestionDtos.AiBatchSuggestionResponse;
import com.factory.central.batchai.web.dto.BatchSuggestionDtos.GenerateSuggestionRequest;
import java.time.Clock;
import java.util.UUID;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

@Service
public class BatchSuggestionService {

    private final BatchAiProperties properties;
    private final BatchAiContextAssembler contextAssembler;
    private final BatchAiRateLimiter rateLimiter;
    private final BatchAiCircuitBreaker circuitBreaker;
    private final ObjectProvider<BatchSuggestionModelClient> modelClient;
    private final BatchSuggestionOutputParser outputParser;
    private final BatchSuggestionSafetyPreFilter safetyPreFilter;
    private final BatchSuggestionPersistenceService persistenceService;
    private final BatchSuggestionResponseMapper responseMapper;
    private final BatchSuggestionStreamPublisher streamPublisher;
    private final ObjectMapper objectMapper;
    private final Clock clock;
    private final BatchAiMetrics batchAiMetrics;

    public BatchSuggestionService(
            BatchAiProperties properties,
            BatchAiContextAssembler contextAssembler,
            BatchAiRateLimiter rateLimiter,
            BatchAiCircuitBreaker circuitBreaker,
            ObjectProvider<BatchSuggestionModelClient> modelClient,
            BatchSuggestionOutputParser outputParser,
            BatchSuggestionSafetyPreFilter safetyPreFilter,
            BatchSuggestionPersistenceService persistenceService,
            BatchSuggestionResponseMapper responseMapper,
            BatchSuggestionStreamPublisher streamPublisher,
            ObjectMapper objectMapper,
            Clock clock,
            BatchAiMetrics batchAiMetrics) {
        this.properties = properties;
        this.contextAssembler = contextAssembler;
        this.rateLimiter = rateLimiter;
        this.circuitBreaker = circuitBreaker;
        this.modelClient = modelClient;
        this.outputParser = outputParser;
        this.safetyPreFilter = safetyPreFilter;
        this.persistenceService = persistenceService;
        this.responseMapper = responseMapper;
        this.streamPublisher = streamPublisher;
        this.objectMapper = objectMapper;
        this.clock = clock;
        this.batchAiMetrics = batchAiMetrics;
    }

    public AiBatchSuggestionResponse generateSuggestion(UUID batchId, GenerateSuggestionRequest request) {
        if (!properties.isEnabled()) {
            batchAiMetrics.recordSuggestion(
                    "unknown",
                    "unknown",
                    BatchAiMetrics.outcomeFromError(BatchAiErrorCode.AI_SUGGESTIONS_DISABLED));
            throw new BatchAiException(
                    BatchAiErrorCode.AI_SUGGESTIONS_DISABLED,
                    "AI batch suggestions are disabled",
                    HttpStatus.SERVICE_UNAVAILABLE);
        }
        SuggestionTriggerType trigger =
                request.triggerType() == null ? SuggestionTriggerType.ON_DEMAND : request.triggerType();
        boolean diagnosticOnly = Boolean.TRUE.equals(request.diagnosticOnly());
        String operatorPrompt = request.operatorPrompt();
        AssembledBatchContext context;
        try {
            context = contextAssembler.assemble(batchId, trigger, diagnosticOnly, operatorPrompt);
        } catch (BatchAiException ex) {
            batchAiMetrics.recordSuggestion(
                    "unknown", "unknown", BatchAiMetrics.outcomeFromError(ex.getCode()));
            throw ex;
        }
        String siteId = context.siteId();
        String lineId = context.lineId();

        if (circuitBreaker.isOpen()) {
            batchAiMetrics.recordSuggestion(
                    siteId, lineId, BatchAiMetrics.outcomeFromError(BatchAiErrorCode.AI_CIRCUIT_OPEN));
            throw new BatchAiException(
                    BatchAiErrorCode.AI_CIRCUIT_OPEN,
                    "AI suggestion provider circuit is open",
                    HttpStatus.SERVICE_UNAVAILABLE);
        }
        try {
            rateLimiter.tryAcquire(batchId);
        } catch (BatchAiException ex) {
            batchAiMetrics.recordSuggestion(siteId, lineId, BatchAiMetrics.outcomeFromError(ex.getCode()));
            throw ex;
        }
        Permit permit = circuitBreaker.acquirePermit();
        var inferenceSample = batchAiMetrics.startInferenceSample();
        boolean inferenceRecorded = false;
        ModelSuggestionOutput parsed;
        try {
            BatchSuggestionModelClient client = modelClient.getIfAvailable();
            if (client == null) {
                batchAiMetrics.recordInference(inferenceSample, "ERROR");
                inferenceRecorded = true;
                batchAiMetrics.recordSuggestion(
                        siteId, lineId, BatchAiMetrics.outcomeFromError(BatchAiErrorCode.AI_SUGGESTIONS_DISABLED));
                throw new ModelClientException(ModelClientException.Reason.CONFIG_INVALID, "LLM client not configured");
            }
            String promptJson;
            try {
                promptJson = objectMapper.writeValueAsString(context.contextSnapshot());
            } catch (Exception ex) {
                batchAiMetrics.recordInference(inferenceSample, "ERROR");
                inferenceRecorded = true;
                batchAiMetrics.recordSuggestion(siteId, lineId, "ERROR");
                throw new BatchAiException(
                        BatchAiErrorCode.VALIDATION_FAILED, "Failed to build AI context", HttpStatus.BAD_REQUEST);
            }
            String systemPrompt =
                    "You are an industrial batch adviser. Respond with JSON only. Never include PII. "
                            + (context.diagnosticOnly()
                                    ? "Diagnostic-only mode: proposedActions must be empty."
                                    : "Propose at most "
                                            + properties.getSuggestions().getMaxProposedActions()
                                            + " setpoint actions from allowedManipulatedTags.");
            var http = client.generate(new BatchSuggestionModelClient.ModelSuggestionRequest(
                    systemPrompt,
                    promptJson,
                    context.diagnosticOnly(),
                    properties.getLlm().getModelId(),
                    properties.getLlm().getPromptVersion()));
            parsed = outputParser.parse(http.rawJson(), context.diagnosticOnly());
            circuitBreaker.recordSuccess(permit);
            batchAiMetrics.recordInference(inferenceSample, "SUCCESS");
            inferenceRecorded = true;
        } catch (ModelClientException ex) {
            circuitBreaker.recordFailure(permit);
            batchAiMetrics.recordInference(
                    inferenceSample, BatchAiMetrics.inferenceStatusFromModelReason(ex.getReason()));
            inferenceRecorded = true;
            BatchAiException mapped = mapModelException(ex);
            batchAiMetrics.recordSuggestion(siteId, lineId, BatchAiMetrics.outcomeFromError(mapped.getCode()));
            throw mapped;
        } catch (RuntimeException ex) {
            circuitBreaker.recordFailure(permit);
            if (!inferenceRecorded) {
                batchAiMetrics.recordInference(inferenceSample, "ERROR");
            }
            batchAiMetrics.recordSuggestion(siteId, lineId, "ERROR");
            throw ex;
        } finally {
            circuitBreaker.releaseIfUnsettled(permit);
        }

        FilterResult filtered = safetyPreFilter.filter(context, parsed.proposedActions());
        AiBatchSuggestionRow row =
                persistenceService.insert(context, properties.getLlm().getModelId(), properties.getLlm().getPromptVersion(), parsed, filtered);
        batchAiMetrics.recordSuggestion(
                siteId,
                lineId,
                BatchAiMetrics.outcomeFromGuardrail(row.guardrailStatus(), context.diagnosticOnly()));
        streamPublisher.publishCreated(row, clock.instant());
        return responseMapper.toResponse(row);
    }

    private static BatchAiException mapModelException(ModelClientException ex) {
        return switch (ex.getReason()) {
            case TIMEOUT -> new BatchAiException(
                    BatchAiErrorCode.AI_PROVIDER_TIMEOUT, ex.getMessage(), HttpStatus.SERVICE_UNAVAILABLE);
            case UNAVAILABLE -> new BatchAiException(
                    BatchAiErrorCode.AI_PROVIDER_UNAVAILABLE, ex.getMessage(), HttpStatus.SERVICE_UNAVAILABLE);
            case MALFORMED_OUTPUT -> new BatchAiException(
                    BatchAiErrorCode.AI_PROVIDER_INVALID_RESPONSE, ex.getMessage(), HttpStatus.SERVICE_UNAVAILABLE);
            case CONFIG_INVALID -> new BatchAiException(
                    BatchAiErrorCode.AI_SUGGESTIONS_DISABLED, ex.getMessage(), HttpStatus.SERVICE_UNAVAILABLE);
        };
    }
}