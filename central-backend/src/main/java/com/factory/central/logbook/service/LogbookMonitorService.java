package com.factory.central.logbook.service;

import com.factory.central.ingestion.LatestTelemetryReader.LiveTagSnapshot;
import com.factory.central.ingestion.LatestTelemetryReader.TagScopeKey;
import com.factory.central.logbook.LogbookProperties;
import com.factory.central.logbook.persistence.LogbookEvidenceReviewJdbcRepository;
import com.factory.central.logbook.persistence.LogbookMonitorJdbcRepository;
import com.factory.central.logbook.web.dto.LogbookReadingDtos.EvidenceReviewView;
import com.factory.central.logbook.persistence.LogbookMonitorJdbcRepository.AdhocLatestRow;
import com.factory.central.logbook.persistence.LogbookMonitorJdbcRepository.RecentFeedRow;
import com.factory.central.logbook.persistence.LogbookMonitorJdbcRepository.WindowSummaryRow;
import com.factory.central.logbook.web.dto.LinkedTelemetryView;
import com.factory.central.logbook.web.dto.LogbookMonitorDtos.CatalogRow;
import com.factory.central.logbook.web.dto.LogbookMonitorDtos.LatestReadingRow;
import com.factory.central.logbook.web.dto.LogbookMonitorDtos.LogbookMonitorOverviewResponse;
import com.factory.central.logbook.web.dto.LogbookMonitorDtos.LogbookMonitorOverviewResponse.MonitorEquipmentItem;
import com.factory.central.logbook.web.dto.LogbookMonitorDtos.LogbookMonitorOverviewResponse.MonitorParameterLatest;
import com.factory.central.logbook.web.dto.LogbookMonitorDtos.LogbookMonitorOverviewResponse.MonitorRecentReadingItem;
import com.factory.central.logbook.web.dto.LogbookMonitorDtos.LogbookMonitorOverviewResponse.MonitorSummary;
import com.factory.central.logbook.web.dto.LogbookMonitorDtos.ValidatedScope;
import com.factory.central.registry.ActiveTagLookup.ActiveTagInfo;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class LogbookMonitorService {

    private final LogbookMonitorJdbcRepository monitorRepository;
    private final LogbookEvidenceReviewJdbcRepository evidenceReviewRepository;
    private final LogbookProperties properties;
    private final LogbookLinkedTelemetryService linkedTelemetryService;

    public LogbookMonitorService(
            LogbookMonitorJdbcRepository monitorRepository,
            LogbookEvidenceReviewJdbcRepository evidenceReviewRepository,
            LogbookProperties properties,
            LogbookLinkedTelemetryService linkedTelemetryService) {
        this.monitorRepository = monitorRepository;
        this.evidenceReviewRepository = evidenceReviewRepository;
        this.properties = properties;
        this.linkedTelemetryService = linkedTelemetryService;
    }

    @Transactional(readOnly = true)
    public LogbookMonitorOverviewResponse overview(ValidatedScope scope) {
        List<CatalogRow> catalogRows = monitorRepository.findActiveCatalog(scope.siteId(), scope.lineId());
        Map<UUID, EquipmentBuilder> equipmentBuilders = assembleEquipment(catalogRows);
        List<UUID> parameterIds = catalogRows.stream()
                .map(CatalogRow::parameterId)
                .filter(id -> id != null)
                .distinct()
                .toList();
        Map<UUID, LatestReadingRow> latestByParameter = new HashMap<>();
        if (!parameterIds.isEmpty()) {
            for (LatestReadingRow row :
                    monitorRepository.findLatestReadingsPerParameter(
                            scope.siteId(), scope.lineId(), parameterIds, scope.from(), scope.to())) {
                latestByParameter.put(row.parameterId(), row);
            }
        }
        for (AdhocLatestRow adhoc :
                monitorRepository.findLatestAdhocReadingsPerIdentity(
                        scope.siteId(), scope.lineId(), scope.from(), scope.to())) {
            EquipmentBuilder equipment = equipmentBuilders.computeIfAbsent(
                    adhoc.equipmentId(),
                    id -> new EquipmentBuilder(
                            adhoc.equipmentId(),
                            adhoc.siteId(),
                            adhoc.lineId(),
                            adhoc.areaName(),
                            adhoc.businessId(),
                            adhoc.qrToken()));
            LatestReadingRow latest = new LatestReadingRow(
                    adhoc.id(),
                    null,
                    adhoc.equipmentId(),
                    adhoc.valueText(),
                    adhoc.valueNumeric(),
                    adhoc.recordedBy(),
                    adhoc.recordedAt(),
                    adhoc.evidenceObjectKey());
            equipment.addParameter(ParameterBuilder.forAdhoc(adhoc.parameterName(), adhoc.unit(), latest));
        }
        List<UUID> linkedIds = catalogRows.stream()
                .map(CatalogRow::linkedTagId)
                .filter(id -> id != null)
                .distinct()
                .toList();
        Map<UUID, ActiveTagInfo> activeById = linkedTelemetryService.resolveActiveTags(linkedIds);
        Map<TagScopeKey, LiveTagSnapshot> snapshots = new HashMap<>();
        if (scope.lineId() != null && !scope.lineId().isBlank()) {
            snapshots.putAll(linkedTelemetryService.snapshotsForScope(scope.siteId(), scope.lineId()));
        } else {
            catalogRows.stream()
                    .map(CatalogRow::lineId)
                    .filter(line -> line != null && !line.isBlank())
                    .distinct()
                    .forEach(line -> snapshots.putAll(linkedTelemetryService.snapshotsForScope(scope.siteId(), line)));
        }
        Map<UUID, String> lineByEquipment = new HashMap<>();
        for (CatalogRow row : catalogRows) {
            lineByEquipment.put(row.equipmentId(), row.lineId());
        }

        int okCount = 0;
        int outOfRangeCount = 0;
        int noReadingCount = 0;
        int discrepancyCount = 0;
        for (EquipmentBuilder builder : equipmentBuilders.values()) {
            for (ParameterBuilder param : builder.parameters()) {
                if (param.unregistered()) {
                    okCount++;
                    continue;
                }
                LatestReadingRow latest = latestByParameter.get(param.parameterId());
                String status = classifyStatus(param.minValue(), param.maxValue(), latest);
                ActiveTagInfo tag =
                        param.linkedTagId() == null ? null : activeById.get(param.linkedTagId());
                String equipLine = lineByEquipment.get(builder.equipmentId());
                LinkedTelemetryView live = equipLine == null
                        ? null
                        : linkedTelemetryService.resolve(
                                param.linkedTagId(),
                                param.discrepancyDelta(),
                                latest == null ? null : latest.valueNumeric(),
                                activeById,
                                snapshots);
                param.setLatest(latest, status, tag, live);
                if (live != null && live.discrepancyFlag()) {
                    discrepancyCount++;
                }
                switch (status) {
                    case "ok" -> okCount++;
                    case "out_of_range" -> outOfRangeCount++;
                    case "no_reading" -> noReadingCount++;
                    default -> {}
                }
            }
        }
        WindowSummaryRow summaryRow =
                monitorRepository.countWindowSummary(scope.siteId(), scope.lineId(), scope.from(), scope.to());
        int feedLimit = properties.getMonitor().getRecentFeedLimit();
        List<LogbookMonitorJdbcRepository.RecentFeedRow> recentRows = monitorRepository.findRecentFeed(
                scope.siteId(), scope.lineId(), scope.from(), scope.to(), feedLimit);
        java.util.Set<UUID> readingIds = new java.util.HashSet<>();
        for (EquipmentBuilder builder : equipmentBuilders.values()) {
            for (ParameterBuilder param : builder.parameters()) {
                UUID latestId = param.latestReadingId();
                if (latestId != null) {
                    readingIds.add(latestId);
                }
            }
        }
        for (LogbookMonitorJdbcRepository.RecentFeedRow row : recentRows) {
            readingIds.add(row.id());
        }
        Map<UUID, EvidenceReviewView> reviewsByReading =
                readingIds.isEmpty() ? Map.of() : evidenceReviewRepository.findByReadingIds(readingIds);
        List<MonitorRecentReadingItem> recent = recentRows.stream()
                .map(row -> toRecentItem(row, reviewsByReading))
                .toList();
        int totalParameters = equipmentBuilders.values().stream()
                .mapToInt(b -> b.parameters().size())
                .sum();
        MonitorSummary summary = new MonitorSummary(
                summaryRow.readingsCount(),
                summaryRow.operatorsCount(),
                totalParameters,
                okCount,
                outOfRangeCount,
                noReadingCount,
                discrepancyCount);
        List<MonitorEquipmentItem> equipment = equipmentBuilders.values().stream()
                .map(builder -> builder.build(reviewsByReading))
                .filter(item -> !item.parameters().isEmpty())
                .toList();
        return new LogbookMonitorOverviewResponse(
                scope.siteId(), scope.lineId(), scope.from(), scope.to(), summary, equipment, recent);
    }

    static String classifyStatus(Double minValue, Double maxValue, LatestReadingRow latest) {
        if (latest == null) {
            return "no_reading";
        }
        Double numeric = latest.valueNumeric();
        if (numeric != null) {
            if (minValue != null && numeric < minValue) {
                return "out_of_range";
            }
            if (maxValue != null && numeric > maxValue) {
                return "out_of_range";
            }
        }
        return "ok";
    }

    private MonitorRecentReadingItem toRecentItem(
            RecentFeedRow row, Map<UUID, EvidenceReviewView> reviewsByReading) {
        String status = row.unregistered()
                ? "ok"
                : classifyStatus(row.minValue(), row.maxValue(), new LatestReadingRow(
                        row.id(),
                        row.parameterId(),
                        row.equipmentId(),
                        row.valueText(),
                        row.valueNumeric(),
                        row.recordedBy(),
                        row.recordedAt(),
                        row.evidenceObjectKey()));
        boolean hasEvidence = row.evidenceObjectKey() != null && !row.evidenceObjectKey().isBlank();
        String evidenceUrl = hasEvidence ? "/api/logbook/readings/" + row.id() + "/evidence" : null;
        return new MonitorRecentReadingItem(
                row.id(),
                row.siteId(),
                row.lineId(),
                row.areaName(),
                row.equipmentId(),
                row.equipmentBusinessId(),
                row.equipmentQrToken(),
                row.parameterId(),
                row.parameterName(),
                row.unit(),
                row.unregistered(),
                row.minValue(),
                row.maxValue(),
                status,
                row.valueText(),
                row.valueNumeric(),
                row.recordedBy(),
                row.recordedAt(),
                hasEvidence,
                evidenceUrl,
                reviewsByReading.get(row.id()));
    }

    private static Map<UUID, EquipmentBuilder> assembleEquipment(List<CatalogRow> rows) {
        Map<UUID, EquipmentBuilder> builders = new LinkedHashMap<>();
        for (CatalogRow row : rows) {
            EquipmentBuilder equipment = builders.computeIfAbsent(
                    row.equipmentId(),
                    id -> new EquipmentBuilder(
                            row.equipmentId(),
                            row.siteId(),
                            row.lineId(),
                            row.areaName(),
                            row.businessId(),
                            row.qrToken()));
            if (row.parameterId() != null) {
                equipment.addParameter(new ParameterBuilder(
                        row.parameterId(),
                        row.parameterName(),
                        row.unit(),
                        row.minValue(),
                        row.maxValue(),
                        row.linkedTagId(),
                        row.discrepancyDelta(),
                        false));
            }
        }
        return builders;
    }

    private static final class EquipmentBuilder {
        private final UUID equipmentId;
        private final String siteId;
        private final String lineId;
        private final String areaName;
        private final String businessId;
        private final UUID qrToken;
        private final List<ParameterBuilder> parameters = new ArrayList<>();

        EquipmentBuilder(
                UUID equipmentId,
                String siteId,
                String lineId,
                String areaName,
                String businessId,
                UUID qrToken) {
            this.equipmentId = equipmentId;
            this.siteId = siteId;
            this.lineId = lineId;
            this.areaName = areaName;
            this.businessId = businessId;
            this.qrToken = qrToken;
        }

        void addParameter(ParameterBuilder parameter) {
            parameters.add(parameter);
        }

        List<ParameterBuilder> parameters() {
            return parameters;
        }

        UUID equipmentId() {
            return equipmentId;
        }

        MonitorEquipmentItem build(Map<UUID, EvidenceReviewView> reviewsByReading) {
            return new MonitorEquipmentItem(
                    equipmentId,
                    siteId,
                    lineId,
                    areaName,
                    businessId,
                    qrToken,
                    parameters.stream()
                            .map(p -> p.build(reviewsByReading))
                            .toList());
        }
    }

    private static final class ParameterBuilder {
        private final UUID parameterId;
        private final String parameterName;
        private final String unit;
        private final Double minValue;
        private final Double maxValue;
        private final UUID linkedTagId;
        private final Double discrepancyDelta;
        private final boolean unregistered;
        private LatestReadingRow latest;
        private String status;
        private ActiveTagInfo activeTag;
        private LinkedTelemetryView liveTelemetry;

        ParameterBuilder(
                UUID parameterId,
                String parameterName,
                String unit,
                Double minValue,
                Double maxValue,
                UUID linkedTagId,
                Double discrepancyDelta,
                boolean unregistered) {
            this.parameterId = parameterId;
            this.parameterName = parameterName;
            this.unit = unit;
            this.minValue = minValue;
            this.maxValue = maxValue;
            this.linkedTagId = linkedTagId;
            this.discrepancyDelta = discrepancyDelta;
            this.unregistered = unregistered;
        }

        static ParameterBuilder forAdhoc(String parameterName, String unit, LatestReadingRow latest) {
            ParameterBuilder builder = new ParameterBuilder(
                    null, parameterName, unit, null, null, null, null, true);
            builder.latest = latest;
            builder.status = "ok";
            return builder;
        }

        boolean unregistered() {
            return unregistered;
        }

        UUID parameterId() {
            return parameterId;
        }

        Double minValue() {
            return minValue;
        }

        Double maxValue() {
            return maxValue;
        }

        UUID linkedTagId() {
            return linkedTagId;
        }

        Double discrepancyDelta() {
            return discrepancyDelta;
        }

        void setLatest(
                LatestReadingRow latest,
                String status,
                ActiveTagInfo activeTag,
                LinkedTelemetryView liveTelemetry) {
            this.latest = latest;
            this.status = status;
            this.activeTag = activeTag;
            this.liveTelemetry = liveTelemetry;
        }

        UUID latestReadingId() {
            return latest == null ? null : latest.id();
        }

        MonitorParameterLatest build(Map<UUID, EvidenceReviewView> reviewsByReading) {
            if (latest == null) {
                return new MonitorParameterLatest(
                        parameterId,
                        parameterName,
                        unit,
                        unregistered,
                        minValue,
                        maxValue,
                        status,
                        null,
                        null,
                        null,
                        null,
                        null,
                        false,
                        null,
                        null,
                        unregistered ? null : linkedTagId,
                        unregistered || activeTag == null ? null : activeTag.tagCode(),
                        unregistered ? null : discrepancyDelta,
                        unregistered ? null : liveTelemetry);
            }
            boolean hasEvidence = latest.evidenceObjectKey() != null && !latest.evidenceObjectKey().isBlank();
            String evidenceUrl = hasEvidence ? "/api/logbook/readings/" + latest.id() + "/evidence" : null;
            EvidenceReviewView review = reviewsByReading.get(latest.id());
            return new MonitorParameterLatest(
                    parameterId,
                    parameterName,
                    unit,
                    unregistered,
                    minValue,
                    maxValue,
                    status,
                    latest.id(),
                    latest.valueText(),
                    latest.valueNumeric(),
                    latest.recordedBy(),
                    latest.recordedAt(),
                    hasEvidence,
                    evidenceUrl,
                    review,
                    unregistered ? null : linkedTagId,
                    unregistered || activeTag == null ? null : activeTag.tagCode(),
                    unregistered ? null : discrepancyDelta,
                    unregistered ? null : liveTelemetry);
        }
    }
}