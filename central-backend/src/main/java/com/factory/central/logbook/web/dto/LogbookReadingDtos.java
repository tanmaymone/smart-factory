package com.factory.central.logbook.web.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class LogbookReadingDtos {

    private LogbookReadingDtos() {}

    public record SubmitRoundReadingsRequest(
            @NotNull UUID equipmentId,
            @Size(max = 128) String submissionId,
            Instant clientCapturedAt,
            @NotNull @Size(min = 1, max = 200) List<@NotNull @Valid ReadingEntryInput> entries) {

        public record ReadingEntryInput(
                UUID parameterId,
                @Size(max = 128) String adhocName,
                @Size(max = 64) String adhocUnit,
                @Size(max = 255) String valueText,
                String evidenceRef) {}
    }

    public record EvidenceReviewView(String verdict, String issues) {}

    public record SubmitRoundReadingsResponse(
            String idempotencyKey,
            UUID equipmentId,
            String siteId,
            String lineId,
            String recordedBy,
            Instant recordedAt,
            int insertedCount,
            int deduplicatedCount,
            List<RecordedReadingItem> readings) {

        public record RecordedReadingItem(
                UUID id,
                UUID parameterId,
                String parameterName,
                String unit,
                boolean unregistered,
                String valueText,
                Double valueNumeric,
                Instant recordedAt,
                Instant clientCapturedAt,
                boolean hasEvidence,
                String evidenceUrl,
                EvidenceReviewView evidenceReview) {}
    }

    public record ReadingHistoryPageResponse(
            List<ReadingHistoryItem> items, int page, int size, long totalElements, int totalPages) {

        public record ReadingHistoryItem(
                UUID id,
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
                String valueText,
                Double valueNumeric,
                String recordedBy,
                Instant recordedAt,
                Instant clientCapturedAt,
                boolean hasEvidence,
                String evidenceUrl,
                EvidenceReviewView evidenceReview,
                String updatedBy,
                String correctionRequestStatus) {}
    }

    public record ReadingSeriesStatsSummary(int sampleCount, Double max, Double avg, Double stdDev) {}

    public record ReadingSeriesStatsBucket(
            Instant time, int sampleCount, Double max, Double avg, Double stdDev) {}

    public record ReadingSeriesResponse(
            UUID equipmentId,
            String equipmentBusinessId,
            UUID parameterId,
            String parameterName,
            String unit,
            Double minValue,
            Double maxValue,
            int limit,
            boolean truncated,
            List<ReadingSeriesPoint> points,
            String interval,
            ReadingSeriesStatsSummary summary,
            List<ReadingSeriesStatsBucket> buckets) {

        public record ReadingSeriesPoint(
                UUID readingId, Instant recordedAt, double valueNumeric, String recordedBy) {}
    }
}