package com.factory.central.report.export;

import com.factory.central.ingestion.read.QualityBucketRow;
import com.factory.central.report.service.ReportContext;
import com.factory.central.report.web.dto.ReportWebDtos.FormatColumn;
import java.io.IOException;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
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
            writeRegisteredSection(writer, data);
            writer.flush();
        } catch (IOException ex) {
            throw new IllegalStateException(ex);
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
        if (s.contains(",") || s.contains("\"") || s.contains("\n")) {
            return "\"" + s.replace("\"", "\"\"") + "\"";
        }
        return s;
    }
}