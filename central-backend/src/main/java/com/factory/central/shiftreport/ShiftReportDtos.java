package com.factory.central.shiftreport;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class ShiftReportDtos {

    private ShiftReportDtos() {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ShiftScheduleWriteRequest(
            @NotBlank @Size(max = 64) String siteId,
            @NotBlank @Size(max = 64) String lineId,
            @NotBlank @Size(max = 128) String name,
            @NotNull LocalTime localStart,
            @NotNull LocalTime localEnd,
            @NotNull @Min(1) @Max(127) Integer weekdayMask,
            @NotNull Boolean enabled) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ShiftScheduleUpdateRequest(
            @NotBlank @Size(max = 128) String name,
            @NotNull LocalTime localStart,
            @NotNull LocalTime localEnd,
            @NotNull @Min(1) @Max(127) Integer weekdayMask,
            @NotNull Boolean enabled) {}

    public record ShiftScheduleResponse(
            UUID id,
            String siteId,
            String lineId,
            String name,
            LocalTime localStart,
            LocalTime localEnd,
            int weekdayMask,
            boolean enabled,
            String ownerActorId,
            String timezone,
            Instant createdAt,
            Instant updatedAt) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ShiftRecipientWriteRequest(
            @NotBlank @Email @Size(max = 320) String email, @NotNull Boolean enabled) {}

    public record ShiftRecipientResponse(
            UUID id, UUID scheduleId, String email, boolean enabled, Instant createdAt) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ShiftReportTriggerRequest(Instant shiftWindowStart, Instant shiftWindowEnd) {}

    public record ShiftReportDryRunResponse(
            Instant shiftWindowStart,
            Instant shiftWindowEnd,
            String timezone,
            String aiStatus,
            String aiErrorCode,
            ShiftReportSnapshot snapshot,
            ShiftReportAiSummary aiSummary) {}

    public record ShiftReportRunResponse(
            UUID id,
            UUID scheduleId,
            String siteId,
            String lineId,
            Instant shiftWindowStart,
            Instant shiftWindowEnd,
            String status,
            long claimEpoch,
            String aiStatus,
            String aiErrorCode,
            Instant createdAt,
            Instant updatedAt,
            List<ShiftDeliveryResponse> deliveries,
            ShiftReportSnapshot snapshot,
            ShiftReportAiSummary aiSummary) {}

    public record ShiftDeliveryResponse(
            UUID id, long attemptNo, String recipientEmail, String outcome, String detail, Instant attemptedAt) {}

    public record ShiftReportRunListItem(
            UUID id,
            UUID scheduleId,
            String siteId,
            String lineId,
            Instant shiftWindowStart,
            Instant shiftWindowEnd,
            String status,
            long claimEpoch,
            String aiStatus,
            Instant createdAt,
            Instant updatedAt) {}

    public record ShiftReportRunPageResponse(
            List<ShiftReportRunListItem> items, int page, int size, long totalElements, int totalPages) {}

    public record ShiftReportSnapshot(
            String siteId,
            String lineId,
            String timezone,
            Instant windowStart,
            Instant windowEnd,
            Instant generatedAt,
            TelemetrySection telemetry,
            CommandsSection commands,
            LogbookSection logbook,
            List<BatchSection> batches) {}

    public record TelemetrySection(
            List<TagStats> tags, long badQualityCount, boolean truncated, List<AlarmNow> alarmsNow) {}

    public record TagStats(
            String tagCode, long sampleCount, Double min, Double max, Double avg, long badQualityCount) {}

    public record AlarmNow(
            String tagCode,
            Double numericValue,
            boolean alarmFrozen,
            Instant sampleTimestamp,
            Instant observedAt) {}

    public record CommandsSection(
            long total, Map<String, Long> byStatus, Map<String, Long> byOriginType, List<CommandFailure> failures) {}

    public record CommandFailure(
            UUID commandId,
            String tagCode,
            String status,
            String originType,
            UUID batchRunId,
            UUID recipeRuleId,
            UUID proposalId,
            UUID aiSuggestionId,
            Instant createdAt) {}

    public record LogbookSection(
            int readingCount,
            int adhocCount,
            int correctionCount,
            int discrepancyCount,
            List<ReadingItem> readings,
            List<CorrectionItem> corrections) {}

    public record ReadingItem(
            UUID readingId,
            UUID parameterId,
            boolean adhoc,
            String name,
            String unit,
            Double valueNumeric,
            String linkedTagCode,
            boolean discrepancy,
            Instant recordedAt) {}

    public record CorrectionItem(
            UUID correctionId, String action, String name, Instant correctedAt) {}

    public record BatchSection(
            UUID batchId,
            String batchCode,
            String status,
            String outcomeGrade,
            String phaseCode,
            List<RuleOutcomeCount> ruleOutcomes) {}

    public record RuleOutcomeCount(String mode, String outcome, long count) {}

    public record ShiftReportAiSummary(
            String executiveSummary,
            List<String> highlights,
            List<AnomalyItem> anomalies,
            List<String> handoffWatchItems,
            String disclaimer,
            Double confidence) {}

    public record AnomalyItem(String statement, List<String> evidenceKeys) {}
}