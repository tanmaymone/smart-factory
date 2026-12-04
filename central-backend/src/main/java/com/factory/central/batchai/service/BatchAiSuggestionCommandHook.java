package com.factory.central.batchai.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.factory.central.batchai.BatchAiMetrics;
import com.factory.central.batchai.domain.ActionGuardrailStatus;
import com.factory.central.batchai.domain.BatchAiErrorCode;
import com.factory.central.batchai.domain.SuggestionGuardrailStatus;
import com.factory.central.batchai.domain.SuggestionStatus;
import com.factory.central.batchai.persistence.AiBatchSuggestionJdbcRepository;
import com.factory.central.batchai.persistence.AiBatchSuggestionRow;
import com.factory.central.batchai.persistence.BatchSuggestionJsonMapper;
import com.factory.central.batchai.service.BatchSuggestionSafetyPreFilter.FilteredAction;
import com.factory.central.command.ai.CommandAiSuggestionHook;
import com.factory.central.recipe.BatchLifecycleSnapshot;
import com.factory.central.recipe.BatchProfileReadPort;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Component
public class BatchAiSuggestionCommandHook implements CommandAiSuggestionHook {

    private final AiBatchSuggestionJdbcRepository repository;
    private final BatchProfileReadPort batchProfileReadPort;
    private final BatchSuggestionJsonMapper jsonMapper;
    private final BatchSuggestionStreamPublisher streamPublisher;
    private final ObjectMapper objectMapper;
    private final BatchAiMetrics batchAiMetrics;

    public BatchAiSuggestionCommandHook(
            AiBatchSuggestionJdbcRepository repository,
            BatchProfileReadPort batchProfileReadPort,
            BatchSuggestionJsonMapper jsonMapper,
            BatchSuggestionStreamPublisher streamPublisher,
            ObjectMapper objectMapper,
            BatchAiMetrics batchAiMetrics) {
        this.repository = repository;
        this.batchProfileReadPort = batchProfileReadPort;
        this.jsonMapper = jsonMapper;
        this.streamPublisher = streamPublisher;
        this.objectMapper = objectMapper;
        this.batchAiMetrics = batchAiMetrics;
    }

    @Override
    @Transactional(readOnly = true)
    public SuggestionInspectionResult inspectForCommand(
            UUID aiSuggestionId,
            Integer aiSuggestionActionIndex,
            String siteId,
            String lineId,
            String resolvedTagCode,
            Instant now) {
        AiBatchSuggestionRow suggestion = repository.findById(aiSuggestionId).orElse(null);
        if (suggestion == null) {
            return rejected(BatchAiErrorCode.AI_SUGGESTION_NOT_FOUND, "Suggestion not found", 404);
        }
        if (!suggestion.siteId().equals(siteId) || !suggestion.lineId().equals(lineId)) {
            return rejected(BatchAiErrorCode.AI_SUGGESTION_MISMATCH, "Suggestion site/line mismatch", 422);
        }
        if (suggestion.diagnosticOnly() || suggestion.guardrailStatus() == SuggestionGuardrailStatus.DIAGNOSTIC_ONLY) {
            return rejected(BatchAiErrorCode.AI_SUGGESTION_MISMATCH, "Suggestion is diagnostic-only", 422);
        }
        if (suggestion.guardrailStatus() == SuggestionGuardrailStatus.BLOCKED_BY_GUARDRAIL) {
            return rejected(
                    BatchAiErrorCode.AI_SUGGESTION_GUARDRAIL_BLOCKED,
                    "Suggestion blocked by guardrail",
                    422);
        }
        if (suggestion.status() != SuggestionStatus.PENDING) {
            return rejected(BatchAiErrorCode.AI_SUGGESTION_NOT_PENDING, "Suggestion is not pending", 409);
        }
        if (!suggestion.expiresAt().isAfter(now)) {
            return rejected(BatchAiErrorCode.AI_SUGGESTION_EXPIRED, "Suggestion expired", 409);
        }
        var batch = batchProfileReadPort.findBatchRun(suggestion.batchRunId()).orElse(null);
        if (batch == null
                || (!"RUNNING".equals(batch.status()) && !"PAUSED".equals(batch.status()))) {
            return rejected(BatchAiErrorCode.BATCH_NOT_ACTIVE_FOR_AI, "Batch is not active for AI", 409);
        }
        if (!suggestion.phaseId().equals(batch.currentPhaseId())) {
            return rejected(BatchAiErrorCode.AI_SUGGESTION_MISMATCH, "Suggestion phase no longer current", 422);
        }
        List<FilteredAction> actions = jsonMapper.readProposedActions(suggestion.proposedActionsJson());
        String tag = resolvedTagCode == null ? "" : resolvedTagCode.trim();
        if (aiSuggestionActionIndex != null) {
            if (aiSuggestionActionIndex < 0 || aiSuggestionActionIndex >= actions.size()) {
                return rejected(BatchAiErrorCode.AI_SUGGESTION_MISMATCH, "Action index out of range", 422);
            }
            FilteredAction action = actions.get(aiSuggestionActionIndex);
            if (!action.tagCode().equalsIgnoreCase(tag)) {
                return rejected(BatchAiErrorCode.AI_SUGGESTION_MISMATCH, "Action tag mismatch", 422);
            }
            if (action.guardrailStatus() == ActionGuardrailStatus.BLOCKED_BY_GUARDRAIL) {
                return rejected(
                        BatchAiErrorCode.AI_SUGGESTION_GUARDRAIL_BLOCKED, "Suggestion action blocked by guardrail", 422);
            }
            return new SuggestionInspectionResult.Valid(
                    suggestion.batchRunId(),
                    aiSuggestionActionIndex,
                    storedValue(action.proposedValue()),
                    action.tagCode());
        }
        List<Integer> matches = new ArrayList<>();
        for (int i = 0; i < actions.size(); i++) {
            FilteredAction action = actions.get(i);
            if (action.tagCode().equalsIgnoreCase(tag)) {
                matches.add(i);
            }
        }
        if (matches.isEmpty()) {
            return rejected(BatchAiErrorCode.AI_SUGGESTION_MISMATCH, "No matching action for tag", 422);
        }
        List<Integer> passed = matches.stream()
                .filter(i -> actions.get(i).guardrailStatus() == ActionGuardrailStatus.PASSED)
                .toList();
        if (passed.isEmpty()) {
            boolean allBlocked = matches.stream()
                    .allMatch(i -> actions.get(i).guardrailStatus() == ActionGuardrailStatus.BLOCKED_BY_GUARDRAIL);
            if (allBlocked) {
                return rejected(
                        BatchAiErrorCode.AI_SUGGESTION_GUARDRAIL_BLOCKED,
                        "All matching actions blocked by guardrail",
                        422);
            }
            return rejected(BatchAiErrorCode.AI_SUGGESTION_MISMATCH, "Ambiguous suggestion action", 422);
        }
        if (passed.size() > 1) {
            return rejected(BatchAiErrorCode.AI_SUGGESTION_MISMATCH, "Multiple passed actions require action index", 422);
        }
        int index = passed.getFirst();
        FilteredAction action = actions.get(index);
        return new SuggestionInspectionResult.Valid(
                suggestion.batchRunId(), index, storedValue(action.proposedValue()), action.tagCode());
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public ClaimResult claimInTransaction(SuggestionClaim claim) {
        AiBatchSuggestionRow suggestion = repository.findById(claim.aiSuggestionId()).orElse(null);
        if (suggestion == null) {
            return notClaimed(BatchAiErrorCode.AI_SUGGESTION_NOT_FOUND, "Suggestion not found", 404);
        }
        BatchLifecycleSnapshot lifecycle = batchProfileReadPort
                .lockBatchRunForShareAndReadLifecycle(suggestion.batchRunId())
                .orElse(null);
        if (lifecycle == null
                || (!"RUNNING".equals(lifecycle.status()) && !"PAUSED".equals(lifecycle.status()))) {
            return notClaimed(BatchAiErrorCode.BATCH_NOT_ACTIVE_FOR_AI, "Batch is not active for AI", 409);
        }
        if (!suggestion.phaseId().equals(lifecycle.currentPhaseId())) {
            return notClaimed(BatchAiErrorCode.AI_SUGGESTION_MISMATCH, "Suggestion phase no longer current", 422);
        }
        List<FilteredAction> actions = jsonMapper.readProposedActions(suggestion.proposedActionsJson());
        if (claim.matchedActionIndex() < 0 || claim.matchedActionIndex() >= actions.size()) {
            return notClaimed(BatchAiErrorCode.AI_SUGGESTION_MISMATCH, "Action index out of range", 422);
        }
        String stored = storedValue(actions.get(claim.matchedActionIndex()).proposedValue());
        SuggestionStatus status = valuesEqual(claim.submittedValueStored(), stored, claim.tagDataType())
                ? SuggestionStatus.ACCEPTED
                : SuggestionStatus.MODIFIED_ACCEPTED;
        int rows = repository.claimAccepted(
                claim.aiSuggestionId(), status, claim.commandId(), claim.actorId(), claim.now());
        if (rows != 1) {
            if (suggestion.expiresAt().isAfter(claim.now()) && suggestion.status() == SuggestionStatus.PENDING) {
                return notClaimed(BatchAiErrorCode.AI_SUGGESTION_NOT_PENDING, "Suggestion is not pending", 409);
            }
            if (!suggestion.expiresAt().isAfter(claim.now())) {
                return notClaimed(BatchAiErrorCode.AI_SUGGESTION_EXPIRED, "Suggestion expired", 409);
            }
            return notClaimed(BatchAiErrorCode.AI_SUGGESTION_NOT_PENDING, "Suggestion could not be claimed", 409);
        }
        return new ClaimResult.Claimed(new SuggestionClaimedEvent(
                claim.aiSuggestionId(),
                suggestion.batchRunId(),
                suggestion.siteId(),
                suggestion.lineId(),
                status.name(),
                claim.commandId(),
                claim.actorId()));
    }

    @Override
    public void afterClaimed(SuggestionClaimedEvent event) {
        batchAiMetrics.recordDisposition(event.siteId(), event.lineId(), event.status(), "NONE");
        repository.findById(event.aiSuggestionId()).ifPresent(row -> streamPublisher.publishUpdated(row, Instant.now()));
    }

    private static SuggestionInspectionResult.Rejected rejected(String code, String message, int status) {
        return new SuggestionInspectionResult.Rejected(code, message, status);
    }

    private static ClaimResult.NotClaimed notClaimed(String code, String message, int status) {
        return new ClaimResult.NotClaimed(code, message, status);
    }

    private String storedValue(Object proposedValue) {
        if (proposedValue == null) {
            return "null";
        }
        if (proposedValue instanceof String text) {
            return text.trim();
        }
        if (proposedValue instanceof Number number) {
            return number.toString();
        }
        if (proposedValue instanceof Boolean flag) {
            return flag.toString();
        }
        JsonNode node = objectMapper.valueToTree(proposedValue);
        if (node.isNumber()) {
            return node.asText();
        }
        return node.asText();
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
            return submitted.trim().equalsIgnoreCase(stored.trim());
        }
    }
}