package com.factory.central.report.service;

import com.factory.central.ingestion.read.QualityBucketRow;
import com.factory.central.ingestion.read.TelemetryBucketAggregation;
import com.factory.central.ingestion.read.TelemetryWindowReadPort;
import com.factory.central.registry.ActiveTagLookup;
import com.factory.central.registry.ActiveTagLookup.ActiveTagInfo;
import com.factory.central.report.ReportProperties;
import com.factory.central.report.export.ReportExportData;
import com.factory.central.report.service.ReportIntervalResolver.ResolvedInterval;
import com.factory.central.report.service.ReportWindowNormalizer.NormalizedWindow;
import com.factory.central.report.web.dto.ReportWebDtos.AreaReportRequest;
import com.factory.central.report.web.dto.ReportWebDtos.ColumnSource;
import com.factory.central.report.web.dto.ReportWebDtos.FormatColumn;
import com.factory.central.report.web.dto.ReportWebDtos.FormatConfig;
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

    private final ActiveTagLookup activeTagLookup;
    private final TelemetryWindowReadPort telemetryRead;
    private final ReportProperties properties;

    public ReportAssemblyService(
            ActiveTagLookup activeTagLookup, TelemetryWindowReadPort telemetryRead, ReportProperties properties) {
        this.activeTagLookup = activeTagLookup;
        this.telemetryRead = telemetryRead;
        this.properties = properties;
    }

    public AssemblyResult assemble(
            AreaReportRequest request,
            ReportContext baseContext,
            ResolvedInterval interval,
            NormalizedWindow window) {
        List<ReportWarning> warnings = new ArrayList<>(baseContext.warnings());
        FormatConfig config = baseContext.formatConfig();
        List<FormatColumn> registered = resolveRegisteredColumns(request, config, warnings);
        List<Instant> bucketStarts = List.of();
        Map<String, Map<Instant, QualityBucketRow>> bucketsByTag = Map.of();
        if (!registered.isEmpty() && !"EXACT_EVENTS".equals(interval.token())) {
            bucketStarts = buildBucketGrid(window.from(), interval.intervalMicros(), interval.bucketCount());
            bucketsByTag = loadBuckets(request, window, interval, baseContext.aggregationMode(), registered, bucketStarts);
        }
        ReportContext ctx = new ReportContext(
                baseContext.lineDisplayName(),
                window,
                baseContext.version(),
                config,
                baseContext.plantName(),
                baseContext.logoPresent(),
                interval.token(),
                interval.bucketCount(),
                registered.size(),
                warnings,
                baseContext.reportScope(),
                request);
        return new AssemblyResult(new ReportExportData(ctx, registered, bucketStarts, bucketsByTag), 0);
    }

    public record AssemblyResult(ReportExportData exportData, int manualRowCount) {}

    private List<FormatColumn> resolveRegisteredColumns(
            AreaReportRequest request, FormatConfig config, List<ReportWarning> warnings) {
        Map<String, ActiveTagInfo> active =
                activeTagLookup.listActiveTags(request.siteId(), request.lineId()).stream()
                        .collect(Collectors.toMap(ActiveTagInfo::tagCode, t -> t, (a, b) -> a));
        List<FormatColumn> out = new ArrayList<>();
        for (FormatColumn col : config.columns()) {
            if (col.source() != ColumnSource.REGISTERED || !col.visible()) {
                continue;
            }
            if (!active.containsKey(col.tagCode())) {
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
}