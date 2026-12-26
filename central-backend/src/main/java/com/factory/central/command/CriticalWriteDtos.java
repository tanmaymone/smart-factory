package com.factory.central.command;

import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

final class CriticalWriteDtos {

    private CriticalWriteDtos() {}

    record CriticalWritePage(
            List<CriticalWriteSummary> items,
            int page,
            int size,
            long totalElements,
            int totalPages) {}

    record CriticalWriteSummary(
            UUID id,
            String siteId,
            String lineId,
            UUID tagId,
            String tagCode,
            String requestedValue,
            String previousValue,
            String minValue,
            String maxValue,
            Boolean writable,
            String dataType,
            String reason,
            String requestedBy,
            Instant requestedAt,
            Instant expiresAt,
            String status,
            String reviewedBy,
            Instant reviewedAt,
            String reviewNote,
            UUID commandId,
            String originType,
            UUID proposalId,
            UUID aiSuggestionId) {}

    record CriticalWriteRejectRequest(@Size(max = 2000) String reason) {}

    record CriticalWriteRejectResponse(UUID id, String status, String reviewNote) {}
}