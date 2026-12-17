package com.factory.central.logbook.web.dto;

import com.factory.central.logbook.web.dto.LogbookReadingDtos.EvidenceReviewView;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class LogbookCorrectionDtos {

    private LogbookCorrectionDtos() {}

    public record CreateCorrectionRequest(
            @NotNull UUID readingId,
            @NotNull String action,
            @Size(max = 255) String proposedValueText,
            @Size(max = 2000) String reason) {}

    public record ReviewCorrectionRequest(@Size(max = 2000) String reviewNote) {}

    public record CreateCorrectionRequestResponse(UUID id, UUID readingId, String status, Instant requestedAt) {}

    public record CorrectionRequestItem(
            UUID id,
            UUID readingId,
            String siteId,
            String lineId,
            UUID equipmentId,
            String equipmentBusinessId,
            UUID parameterId,
            String parameterName,
            String unit,
            boolean unregistered,
            Double minValue,
            Double maxValue,
            String action,
            String status,
            String priorValueText,
            Double priorValueNumeric,
            String proposedValueText,
            Double proposedValueNumeric,
            String newValueText,
            Double newValueNumeric,
            String reason,
            String recordedBy,
            Instant recordedAt,
            boolean hasEvidence,
            String evidenceUrl,
            EvidenceReviewView evidenceReview,
            String requestedBy,
            Instant requestedAt,
            String reviewedBy,
            Instant reviewedAt,
            String reviewNote,
            UUID correctionRecordId) {}

    public record CorrectionRequestPageResponse(
            List<CorrectionRequestItem> items, int page, int size, long totalElements, int totalPages) {}

    public record CreateAssignmentRequest(
            @jakarta.validation.constraints.NotBlank @Size(max = 255) String operatorActorId,
            @jakarta.validation.constraints.NotBlank @Size(max = 255) String supervisorActorId,
            @jakarta.validation.constraints.NotBlank @Size(max = 64) String siteId) {}

    public record OperatorSupervisorAssignmentResponse(
            String operatorActorId,
            String operatorDisplayName,
            String supervisorActorId,
            String supervisorDisplayName,
            String siteId,
            String assignedBy,
            Instant assignedAt) {}

    public record LogbookAuditEventItem(
            UUID id,
            String kind,
            String action,
            String siteId,
            String lineId,
            String entityId,
            String actorId,
            String summary,
            String detailsJson,
            Instant occurredAt,
            String evidenceUrl,
            EvidenceReviewView evidenceReview) {}

    public record LogbookAuditPageResponse(
            List<LogbookAuditEventItem> items, int page, int size, long totalElements, int totalPages) {}
}