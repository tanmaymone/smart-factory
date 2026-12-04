package com.factory.central.batchai.persistence;

import com.factory.central.batchai.domain.SuggestionDismissalReason;
import com.factory.central.batchai.domain.SuggestionGuardrailStatus;
import com.factory.central.batchai.domain.SuggestionStatus;
import com.factory.central.batchai.domain.SuggestionTriggerType;
import java.time.Instant;
import java.util.UUID;

public record AiBatchSuggestionRow(
        UUID id,
        UUID batchRunId,
        UUID phaseId,
        String siteId,
        String lineId,
        SuggestionTriggerType triggerType,
        String modelId,
        String promptVersion,
        boolean diagnosticOnly,
        String contextSnapshotJson,
        String summaryText,
        Double confidenceScore,
        String evidenceCitedJson,
        String proposedActionsJson,
        SuggestionGuardrailStatus guardrailStatus,
        SuggestionStatus status,
        Instant expiresAt,
        Instant createdAt,
        UUID commandId,
        String reviewedBy,
        Instant reviewedAt,
        SuggestionDismissalReason dismissalReason,
        String reviewNote) {}