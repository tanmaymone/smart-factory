package com.factory.central.report.export;

import com.factory.central.ingestion.read.QualityBucketRow;
import com.factory.central.logbook.read.AreaReportReadPort.ManualReadingRow;
import com.factory.central.report.service.ReportContext;
import com.factory.central.report.web.dto.ReportWebDtos.CombinedLayout;
import com.factory.central.report.web.dto.ReportWebDtos.FormatColumn;
import com.factory.central.report.web.dto.ReportWebDtos.ReportScope;
import java.io.IOException;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

@Component
public class ReportCsvExporter {

    public void write(OutputStream out, ReportExportData data, ZoneId zone) {
        ReportContext ctx = data.context();
        try (OutputStreamWriter writer = new OutputStreamWriter(out, StandardCharsets.UTF_8)) {
            writer.write('\ufeff');
            ReportExportHeaders.writeCsvMeta(writer, ctx, zone);
            writer.write("\n");
            if (ctx.request().reportScope() == ReportScope.MANUAL_ONLY
                    || (ctx.request().reportScope() == ReportScope.COMBINED
                            && ctx.combinedLayout() == CombinedLayout.SECTIONS)) {
                writeManualSection(writer, data.manualRows());
            }
            if (ctx.request().reportScope() != ReportScope.MANUAL_ONLY) {
                if (ctx.request().reportScope() == ReportScope.COMBINED && ctx.combinedLayout() == CombinedLayout.SECTIONS) {
                    writer.write("\n");
                }
                writeRegisteredSection(writer, data);
                if (ctx.request().reportScope() == ReportScope.COMBINED
                        && ctx.combinedLayout() == CombinedLayout.ALIGNED_GRID) {
                    writer.write("\n");
                    writeAlignedManual(writer, data);
                }
            }
            writer.flush();
        } catch (IOException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private static void writeManualSection(java.io.Writer writer, List<ManualReadingRow> rows) throws IOException {
        writer.write("recordedAt,equipment,parameter,value,source\n");
        List<ManualReadingRow> ordered = new ArrayList<>(rows);
        ordered.sort(Comparator.comparing(ManualReadingRow::recordedAt).thenComparing(ManualReadingRow::id));
        for (ManualReadingRow row : ordered) {
            String param = row.parameterId() != null ? nullToEmpty(row.parameterName()) : nullToEmpty(row.adhocName());
            String source = row.parameterId() != null ? "MANUAL" : "AD_HOC";
            writer.write(csv(row.recordedAt().toString()));
            writer.write(",");
            writer.write(csv(row.equipmentBusinessId()));
            writer.write(",");
            writer.write(csv(param));
            writer.write(",");
            writer.write(csv(row.valueText()));
            writer.write(",");
            writer.write(source);
            writer.write("\n");
        }
    }

    private static void writeRegisteredSection(java.io.Writer writer, ReportExportData data) throws IOException {
        ReportContext ctx = data.context();
        if ("EXACT_EVENTS".equals(ctx.resolvedInterval())) {
            return;
        }
        writer.write("bucketStart");
        for (FormatColumn col : data.registeredColumns()) {
            writer.write(",");
            writer.write(csv(col.label()));
        }
        writer.write(",quality\n");
        for (Instant bucket : data.bucketStarts()) {
            writer.write(csv(bucket.toString()));
            String quality = "";
            for (FormatColumn col : data.registeredColumns()) {
                QualityBucketRow row = data.bucketsByTag()
                        .getOrDefault(col.tagCode(), Map.of())
                        .get(bucket);
                writer.write(",");
                writer.write(csv(formatValue(row)));
                if (row != null && row.quality() != null) {
                    quality = row.quality();
                }
            }
            writer.write(",");
            writer.write(csv(quality));
            writer.write("\n");
        }
    }

    private static void writeAlignedManual(java.io.Writer writer, ReportExportData data) throws IOException {
        ReportContext ctx = data.context();
        long intervalMicros = ChronoUnit.MICROS.between(
                data.bucketStarts().getFirst(),
                data.bucketStarts().size() > 1
                        ? data.bucketStarts().get(1)
                        : ctx.window().to());
        if (intervalMicros <= 0) {
            return;
        }
        writer.write("bucketStart,manualValue\n");
        Map<Long, ManualReadingRow> lastByBucket = new java.util.HashMap<>();
        for (ManualReadingRow row : data.manualRows()) {
            long idx = Math.floorDiv(
                    ChronoUnit.MICROS.between(ctx.window().from(), row.recordedAt()), intervalMicros);
            if (idx < 0 || idx >= data.bucketStarts().size()) {
                continue;
            }
            lastByBucket.merge(
                    idx,
                    row,
                    (a, b) -> {
                        int cmp = a.recordedAt().compareTo(b.recordedAt());
                        if (cmp < 0) {
                            return b;
                        }
                        if (cmp > 0) {
                            return a;
                        }
                        return a.id().compareTo(b.id()) >= 0 ? a : b;
                    });
        }
        for (int i = 0; i < data.bucketStarts().size(); i++) {
            ManualReadingRow row = lastByBucket.get((long) i);
            writer.write(csv(data.bucketStarts().get(i).toString()));
            writer.write(",");
            writer.write(csv(row == null ? "" : row.valueText()));
            writer.write("\n");
        }
    }

    private static String formatValue(QualityBucketRow row) {
        if (row == null) {
            return "";
        }
        if (row.numericValue() != null) {
            return row.numericValue().toString();
        }
        if (row.booleanValue() != null) {
            return row.booleanValue().toString();
        }
        return row.stringValue() == null ? "" : row.stringValue();
    }

    private static String csv(String raw) {
        if (raw == null) {
            return "";
        }
        String s = raw;
        if (!s.isEmpty()) {
            char c = s.charAt(0);
            if (c == '=' || c == '+' || c == '-' || c == '@' || c == '\t' || c == '\r') {
                s = "'" + s;
            }
        }
        if (s.contains(",") || s.contains("\"") || s.contains("\n")) {
            return "\"" + s.replace("\"", "\"\"") + "\"";
        }
        return s;
    }

    private static String nullToEmpty(String v) {
        return v == null ? "" : v;
    }
}