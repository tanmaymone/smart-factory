package com.factory.central.report.export;

import com.factory.central.report.service.ReportContext;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

public final class ReportExportHeaders {

    private static final DateTimeFormatter INSTANT_FMT =
            DateTimeFormatter.ISO_OFFSET_DATE_TIME.withZone(ZoneId.of("UTC"));

    private ReportExportHeaders() {}

    public static void writeCsvMeta(java.io.Writer writer, ReportContext ctx, ZoneId zone) throws java.io.IOException {
        writer.write("Doc No," + esc(ctx.docNo()) + "\n");
        writer.write("Rev. No," + ctx.revNo() + "\n");
        if (ctx.effectiveDate() != null) {
            writer.write("Eff. Date," + ctx.effectiveDate() + "\n");
        }
        writer.write("Plant," + esc(ctx.plantName()) + "\n");
        writer.write("Logbook Caption," + esc(ctx.caption()) + "\n");
        writer.write("Area," + esc(ctx.areaName()) + "\n");
        writer.write("Scope," + ctx.request().reportScope().name() + "\n");
        writer.write("From," + esc(INSTANT_FMT.format(ctx.window().from().atZone(zone))) + "\n");
        writer.write("To," + esc(INSTANT_FMT.format(ctx.window().to().atZone(zone))) + "\n");
        writer.write("Interval," + esc(ctx.resolvedInterval()) + "\n");
        writer.write("Aggregation," + ctx.aggregationMode().name() + "\n");
    }

    private static String esc(String raw) {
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
}