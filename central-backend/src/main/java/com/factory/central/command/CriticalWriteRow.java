package com.factory.central.command;

import java.time.Instant;
import java.util.UUID;

public record CriticalWriteRow(
        UUID id,
        String siteId,
        String lineId,
        UUID tagId,
        String tagCode,
        String requestedValue,
        String previousValue,
        String reason,
        String requestedBy,
        Instant requestedAt,
        Instant expiresAt,
        CriticalWriteStatus status,
        String reviewedBy,
        Instant reviewedAt,
        String reviewNote,
        UUID commandId,
        CommandOriginType originType,
        UUID batchRunId,
        UUID recipeRuleId,
        UUID proposalId,
        UUID aiSuggestionId,
        Integer aiSuggestionActionIndex) {}