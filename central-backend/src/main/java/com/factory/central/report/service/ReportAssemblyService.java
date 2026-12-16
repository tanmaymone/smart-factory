package com.factory.central.report.service;

import com.factory.central.ingestion.read.QualityBucketRow;
import com.factory.central.ingestion.read.TelemetryBucketAggregation;
import com.factory.central.ingestion.read.TelemetryWindowReadPort;
import com.factory.central.logbook.read.AreaReportReadPort;
import com.factory.central.logbook.read.AreaReportReadPort.LinkedTagRef;
import com.factory.central.logbook.read.AreaReportReadPort.ManualReadingRow;
import com.factory.central.report.ReportProperties;
import com.factory.central.report.export.ReportExportData;
import com.factory.central.report.persistence.ReportJdbcRepository.ReportVersionRow;
import com.factory.central.report.service.ReportIntervalResolver.ResolvedInterval;
import com.factory.central.report.service.ReportWindowNormalizer.NormalizedWindow;
import com.factory.central.report.web.dto.ReportWebDtos.AreaReportRequest;
import com.factory.central.report.web.dto.ReportWebDtos.ColumnSource;
import com.factory.central.report.web.dto.ReportWebDtos.FormatColumn;
import com.factory.central.report.web.dto.ReportWebDtos.FormatConfig;
import com.factory.central.report.web.dto.ReportWebDtos.ReportScope;
import com.factory.central.report.web.dto.ReportWebDtos.ReportWarning;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;

@Service
public class ReportAssemblyService {

    private final AreaReportReadPort areaRead;
    private final TelemetryWindowReadPort telemetryRead;
    private final ReportProperties properties;

    public ReportAssemblyService(
            AreaReportReadPort areaRead, TelemetryWindowReadPort telemetryRead, ReportProperties properties) {
        this.areaRead = areaRead;
        this.telemetryRead = telemetryRead;
        this.properties = properties;
    }

    public AssemblyResult assemble(
            AreaReportRequest request,
            ReportContext baseContext,
            ResolvedInterval interval,
            NormalizedWindow window) {
        List<ReportWarning> warnings = new ArrayList<>(baseContext.warnings());
        List<ManualReadingRow> manualRows = List.of();
        if (baseContext.scopeIncludesManual()) {
            manualRows = loadManualBounded(request, window);
        }
        FormatConfig config = baseContext.formatConfig();
        List<FormatColumn> registered = resolveRegisteredColumns(request, config, warnings);
        List<Instant> bucketStarts = List.of();
        Map<String, Map<Instant, QualityBucketRow>> bucketsByTag = Map.of();
        if (!registered.isEmpty() && !"EXACT_EVENTS".equals(interval.token())) {
            bucketStarts = buildBucketGrid(window.from(), interval.intervalMicros(), interval.bucketCount());
            bucketsByTag = loadBuckets(request, window, interval, baseContext.aggregationMode(), registered, bucketStarts);
        }
        ReportContext ctx = new ReportContext(
                baseContext.area(),
                window,
                baseContext.version(),
                config,
                baseContext.plantName(),
                baseContext.logoPresent(),
                interval.token(),
                interval.bucketCount(),
                registered.size(),
                warnings,
                request);
        return new AssemblyResult(new ReportExportData(ctx, manualRows, registered, bucketStarts, bucketsByTag), manualRows.size());
    }

    public record AssemblyResult(ReportExportData exportData, int manualRowCount) {}

    private List<FormatColumn> resolveRegisteredColumns(
            AreaReportRequest request, FormatConfig config, List<ReportWarning> warnings) {
        if (request.reportScope() == ReportScope.MANUAL_ONLY) {
            return List.of();
        }
        Map<String, LinkedTagRef> linked = areaRead.linkedTags(request.siteId(), request.lineId(), request.areaId()).stream()
                .collect(Collectors.toMap(LinkedTagRef::tagCode, t -> t, (a, b) -> a));
        List<FormatColumn> out = new ArrayList<>();
        for (FormatColumn col : config.columns()) {
            if (col.source() != ColumnSource.REGISTERED || !col.visible()) {
                continue;
            }
            LinkedTagRef tag = linked.get(col.tagCode());
            if (tag == null || !"ACTIVE".equals(tag.lifecycle())) {
                warnings.add(new ReportWarning("INACTIVE_TAG_OMITTED", "Omitted inactive tag " + col.tagCode()));
                continue;
            }
            out.add(col);
        }
        out.sort(Comparator.comparingInt(FormatColumn::order));
        return out;
    }

    private Map<String, Map<Instant, QualityBucketRow>> loadBuckets(
            AreaReportRequest request,
            NormalizedWindow window,
            ResolvedInterval interval,
            com.factory.central.report.web.dto.ReportWebDtos.AggregationMode aggregationMode,
            List<FormatColumn> registered,
            List<Instant> bucketStarts) {
        Set<String> tagCodes = registered.stream().map(FormatColumn::tagCode).collect(Collectors.toCollection(HashSet::new));
        TelemetryBucketAggregation agg = switch (aggregationMode) {
            case LAST_IN_BUCKET -> TelemetryBucketAggregation.LAST_IN_BUCKET;
            case AVG -> TelemetryBucketAggregation.AVG;
            case MIN_MAX_AVG -> TelemetryBucketAggregation.MIN_MAX_AVG;
        };
        List<QualityBucketRow> rows = telemetryRead.readQualityBuckets(
                request.siteId(),
                request.lineId(),
                tagCodes,
                window.from(),
                window.to(),
                interval.postgresInterval(),
                agg,
                properties.getTelemetryQueryTimeoutMs());
        Map<String, Map<Instant, QualityBucketRow>> byTag = new HashMap<>();
        for (QualityBucketRow row : rows) {
            byTag.computeIfAbsent(row.tagCode(), k -> new HashMap<>()).put(row.bucketStart(), row);
        }
        return byTag;
    }

    static List<Instant> buildBucketGrid(Instant from, long intervalMicros, int bucketCount) {
        List<Instant> starts = new ArrayList<>(bucketCount);
        for (int k = 0; k < bucketCount; k++) {
            starts.add(from.plus(k * intervalMicros, ChronoUnit.MICROS));
        }
        return starts;
    }

    private List<ManualReadingRow> loadManualBounded(AreaReportRequest request, NormalizedWindow window) {
        List<ManualReadingRow> all = new ArrayList<>();
        Instant cursorAt = null;
        java.util.UUID cursorId = null;
        while (true) {
            var page = areaRead.readManualPage(
                    request.siteId(),
                    request.lineId(),
                    request.areaId(),
                    window.from(),
                    window.to(),
                    cursorAt,
                    cursorId,
                    500);
            all.addAll(page.rows());
            if (all.size() > properties.getManualRowCap()) {
                throw AreaReportService.rowCap();
            }
            if (!page.hasMore()) {
                return all;
            }
            cursorAt = page.nextCursorRecordedAt();
            cursorId = page.nextCursorId();
        }
    }
}