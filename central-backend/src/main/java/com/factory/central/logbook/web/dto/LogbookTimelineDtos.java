package com.factory.central.logbook.web.dto;

import com.factory.central.logbook.web.dto.LogbookReadingDtos.EvidenceReviewView;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class LogbookTimelineDtos {

    private LogbookTimelineDtos() {}

    public record ShiftTimelinePageResponse(
            String siteId,
            String lineId,
            Instant from,
            Instant to,
            int page,
            int size,
            long totalElements,
            int totalPages,
            List<ShiftTimelineItem> items) {}

    public record ShiftTimelineItem(
            UUID eventId,
            String eventType,
            Instant occurredAt,
            String siteId,
            String lineId,
            String actorId,
            String summary,
            CommandDetail command,
            ReadingDetail reading,
            CorrectionDetail correction) {

        public record CommandDetail(
                UUID commandId,
                String tagCode,
                String requestedValue,
                String previousValue,
                String appliedValue,
                String status,
                String reason,
                String rejectionReason,
                Instant ackedAt) {}

        public record ReadingDetail(
                UUID readingId,
                UUID equipmentId,
                String equipmentBusinessId,
                String areaName,
                UUID parameterId,
                String parameterName,
                String unit,
                boolean unregistered,
                String valueText,
                Double valueNumeric,
                boolean hasEvidence,
                String evidenceUrl,
                EvidenceReviewView evidenceReview,
                String updatedBy) {}

        public record CorrectionDetail(
                UUID correctionId,
                UUID requestId,
                UUID readingId,
                String action,
                UUID equipmentId,
                String equipmentBusinessId,
                UUID parameterId,
                String parameterName,
                String unit,
                boolean unregistered,
                String priorValueText,
                Double priorValueNumeric,
                String newValueText,
                Double newValueNumeric,
                String recordedBy,
                Instant recordedAt,
                String requestedBy,
                String correctedBy,
                String reason,
                String reviewNote) {}
    }
}