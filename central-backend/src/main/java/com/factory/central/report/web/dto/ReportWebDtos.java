package com.factory.central.report.web.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public final class ReportWebDtos {

    private ReportWebDtos() {}

    public enum ReportScope {
        MANUAL_ONLY,
        REGISTERED_ONLY,
        COMBINED
    }

    public enum AggregationMode {
        LAST_IN_BUCKET,
        AVG,
        MIN_MAX_AVG
    }

    public enum CombinedLayout {
        SECTIONS,
        ALIGNED_GRID
    }

    public enum PageOrientation {
        PORTRAIT,
        LANDSCAPE
    }

    public enum PaperSize {
        A4,
        LETTER
    }

    public enum ReportFileFormat {
        PDF,
        XLSX,
        CSV
    }

    public enum ColumnSource {
        REGISTERED,
        MANUAL_CATALOG
    }

    public record SiteBrandingResponse(
            String siteId,
            String plantName,
            String storedPlantDisplayName,
            boolean logoPresent,
            String logoContentType,
            Instant updatedAt) {}

    public record SiteBrandingUpdateRequest(@Size(max = 255) String plantDisplayName) {}

    public record SiteBrandingLogoResponse(String siteId, String logoContentType, long sizeBytes, Instant updatedAt) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record FormatColumn(
            @NotNull ColumnSource source,
            @Size(max = 128) String tagCode,
            UUID parameterId,
            @NotBlank @Size(max = 128) String label,
            @Size(max = 64) String unit,
            Double minValue,
            Double maxValue,
            boolean visible,
            @Min(0) int order) {}

    public record PageLayout(@NotNull PageOrientation orientation, @NotNull PaperSize paper) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record FormatConfig(
            int schemaVersion,
            boolean showLogo,
            boolean showPlantName,
            boolean showAreaName,
            @NotNull ReportScope defaultReportScope,
            @NotBlank @Size(max = 16) String defaultInterval,
            @NotNull AggregationMode aggregationMode,
            @NotNull CombinedLayout combinedLayout,
            @NotNull @Valid PageLayout page,
            @Size(max = 240) String footerNote,
            @NotNull List<@Valid FormatColumn> columns) {}

    public record ReportDraftCreateRequest(
            @NotBlank @Size(max = 64) String siteId,
            @NotBlank @Size(max = 64) String lineId,
            @NotBlank @Size(max = 32) String reportScope) {}

    public record ReportDraftUpdateRequest(
            @NotNull @Min(1) Integer expectedDraftRevision,
            @Size(max = 64) String docNo,
            LocalDate effectiveDate,
            @Size(max = 160) String captionTemplate,
            @NotNull @Valid FormatConfig formatConfig) {}

    public record ReportPublishRequest(
            @NotNull @Min(1) Integer expectedDraftRevision,
            @NotBlank @Size(max = 64) String docNo,
            @NotNull LocalDate effectiveDate) {}

    public record ReportVersionResponse(
            UUID id,
            UUID formatId,
            String siteId,
            String lineId,
            ReportScope reportScope,
            int versionNumber,
            String status,
            int draftRevision,
            Integer revNo,
            String docNo,
            LocalDate effectiveDate,
            String captionTemplate,
            FormatConfig formatConfig,
            String configHash,
            String createdBy,
            Instant createdAt,
            String publishedBy,
            Instant publishedAt) {}

    public record AreaReportRequest(
            @NotBlank @Size(max = 64) String siteId,
            @NotBlank @Size(max = 64) String lineId,
            @NotBlank @Size(max = 32) String reportScope,
            Instant from,
            Instant to,
            @Size(max = 16) String interval,
            AggregationMode aggregationMode,
            ReportFileFormat format,
            UUID formatVersionId) {}

    public record ReportWarning(String code, String message) {}

    public record AreaReportPreviewResponse(
            String docNo,
            int revNo,
            LocalDate effectiveDate,
            UUID formatVersionId,
            String formatStatus,
            String plantName,
            String reportCaption,
            boolean logoPresent,
            String areaName,
            ReportScope reportScope,
            Instant from,
            Instant to,
            String resolvedInterval,
            AggregationMode aggregationMode,
            int bucketCount,
            int registeredColumnCount,
            List<ReportWarning> warnings) {}

    public record AreaSummaryResponse(UUID id, String name, int linkedTagCount, int catalogParamCount) {}

    public record FormatVersionSummaryResponse(
            UUID formatId,
            UUID versionId,
            ReportScope reportScope,
            String status,
            Integer revNo,
            int versionNumber) {}
}