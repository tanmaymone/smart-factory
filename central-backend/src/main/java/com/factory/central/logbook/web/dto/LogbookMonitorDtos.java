package com.factory.central.logbook.web.dto;

import com.factory.central.logbook.web.dto.LogbookReadingDtos.EvidenceReviewView;
import com.factory.central.logbook.web.dto.LinkedTelemetryView;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class LogbookMonitorDtos {

    private LogbookMonitorDtos() {}

    public record ValidatedScope(String siteId, String lineId, Instant from, Instant to) {}

    public record LogbookMonitorOverviewResponse(
            String siteId,
            String lineId,
            Instant from,
            Instant to,
            MonitorSummary summary,
            List<MonitorEquipmentItem> equipment,
            List<MonitorRecentReadingItem> recentReadings) {

        public record MonitorSummary(
                long readingsCount,
                long operatorsCount,
                int totalParameters,
                int okCount,
                int outOfRangeCount,
                int noReadingCount,
                int discrepancyCount) {}

        public record MonitorEquipmentItem(
                UUID equipmentId,
                String siteId,
                String lineId,
                String areaName,
                String businessId,
                UUID qrToken,
                List<MonitorParameterLatest> parameters) {}

        public record MonitorParameterLatest(
                UUID parameterId,
                String parameterName,
                String unit,
                boolean unregistered,
                Double minValue,
                Double maxValue,
                String status,
                UUID latestReadingId,
                String latestValueText,
                Double latestValueNumeric,
                String recordedBy,
                Instant recordedAt,
                boolean hasEvidence,
                String evidenceUrl,
                EvidenceReviewView evidenceReview,
                UUID linkedTagId,
                String linkedTagCode,
                Double discrepancyDelta,
                LinkedTelemetryView liveTelemetry) {}

        public record MonitorRecentReadingItem(
                UUID readingId,
                String siteId,
                String lineId,
                String areaName,
                UUID equipmentId,
                String equipmentBusinessId,
                UUID equipmentQrToken,
                UUID parameterId,
                String parameterName,
                String unit,
                boolean unregistered,
                Double minValue,
                Double maxValue,
                String status,
                String valueText,
                Double valueNumeric,
                String recordedBy,
                Instant recordedAt,
                boolean hasEvidence,
                String evidenceUrl,
                EvidenceReviewView evidenceReview) {}
    }

    public record LogbookExportCountResponse(
            long count, String siteId, String lineId, Instant from, Instant to) {}

    public record ExportReadingRow(
            UUID readingId,
            String siteId,
            String lineId,
            String areaName,
            String equipmentBusinessId,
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
            String evidenceReviewVerdict,
            String evidenceReviewIssues) {}

    public record LatestReadingRow(
            UUID id,
            UUID parameterId,
            UUID equipmentId,
            String valueText,
            Double valueNumeric,
            String recordedBy,
            Instant recordedAt,
            String evidenceObjectKey) {}

    public record CatalogRow(
            UUID equipmentId,
            String siteId,
            String lineId,
            String areaName,
            String businessId,
            UUID qrToken,
            UUID parameterId,
            String parameterName,
            String unit,
            Double minValue,
            Double maxValue,
            UUID linkedTagId,
            Double discrepancyDelta) {}
}