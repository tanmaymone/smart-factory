package com.factory.central.batchai.web.dto;

import com.factory.central.batchai.domain.ActionGuardrailStatus;
import com.factory.central.batchai.domain.SuggestionDismissalReason;
import com.factory.central.batchai.domain.SuggestionGuardrailStatus;
import com.factory.central.batchai.domain.SuggestionStatus;
import com.factory.central.batchai.domain.SuggestionTriggerType;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class BatchSuggestionDtos {

    private BatchSuggestionDtos() {}

    public record GenerateSuggestionRequest(
            SuggestionTriggerType triggerType,
            Boolean diagnosticOnly,
            @Size(max = 500) String operatorPrompt) {}

    public record DismissSuggestionRequest(
            @NotNull SuggestionDismissalReason reason, @Size(max = 1000) String reviewNote) {}

    public record ProposedActionDto(
            int actionIndex,
            String tagCode,
            Object proposedValue,
            Double currentValue,
            String unit,
            String rationale,
            String expectedEffect,
            ActionGuardrailStatus guardrailStatus,
            List<String> guardrailFailureCodes,
            List<String> guardrailFailureDetails) {}

    public record AiBatchSuggestionResponse(
            UUID id,
            UUID batchRunId,
            UUID phaseId,
            String siteId,
            String lineId,
            SuggestionTriggerType triggerType,
            String modelId,
            String promptVersion,
            boolean diagnosticOnly,
            String summaryText,
            Double confidenceScore,
            List<String> evidenceCited,
            List<ProposedActionDto> proposedActions,
            SuggestionGuardrailStatus guardrailStatus,
            SuggestionStatus status,
            Instant expiresAt,
            Instant createdAt,
            UUID commandId,
            String reviewedBy,
            Instant reviewedAt,
            SuggestionDismissalReason dismissalReason,
            String reviewNote) {}

    public record AiBatchSuggestionPageResponse(
            List<AiBatchSuggestionResponse> items,
            int page,
            int size,
            long totalElements,
            int totalPages) {}

    public record MissingMetadataItem(String category, String target, String message) {}
}