package com.factory.central.logbook.service;

import com.factory.central.logbook.web.dto.LogbookMonitorDtos.ExportReadingRow;
import java.io.IOException;
import java.io.OutputStream;
import java.io.Writer;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

@Component
public class LogbookCsvWriter {

    private static final byte[] UTF8_BOM = {(byte) 0xEF, (byte) 0xBB, (byte) 0xBF};
    private static final String HEADER =
            "reading_id,site_id,line_id,area,equipment_id,parameter,unit,min_value,max_value,value_text,value_numeric,status,recorded_by,recorded_at,client_captured_at,has_evidence,evidence_review_verdict,evidence_review_issues,parameter_source";
    private static final Pattern NUMERIC_VALUE_TEXT =
            Pattern.compile("^[+-]?(?:\\d+\\.?\\d*|\\.\\d+)(?:[eE][+-]?\\d+)?$");

    public void writeBomAndHeader(OutputStream outputStream, Writer writer) throws IOException {
        outputStream.write(UTF8_BOM);
        writer.write(HEADER);
        writer.write("\r\n");
    }

    public void writeRow(Writer writer, ExportReadingRow row) throws IOException {
        String status = LogbookMonitorService.classifyStatus(row.minValue(), row.maxValue(), latestStub(row));
        writer.write(String.join(
                ",",
                cell(row.readingId().toString(), false, false),
                cell(row.siteId(), true, false),
                cell(row.lineId(), true, false),
                cell(nullToEmpty(row.areaName()), true, false),
                cell(row.equipmentBusinessId(), true, false),
                cell(row.parameterName(), true, false),
                cell(nullToEmpty(row.unit()), true, false),
                cell(formatDouble(row.minValue()), false, true),
                cell(formatDouble(row.maxValue()), false, true),
                cellValueText(row.valueText(), row.valueNumeric()),
                cell(formatDouble(row.valueNumeric()), false, true),
                cell(status, true, false),
                cell(row.recordedBy(), true, false),
                cell(row.recordedAt().toString(), false, false),
                cell(row.clientCapturedAt() == null ? "" : row.clientCapturedAt().toString(), false, false),
                cell(row.hasEvidence() ? "true" : "false", false, false),
                cell(nullToEmpty(row.evidenceReviewVerdict()), true, false),
                cell(
                        row.evidenceReviewIssues() == null
                                ? ""
                                : neutralizeFormula(
                                        row.evidenceReviewIssues().replace("\r", " ").replace("\n", " ")),
                        true,
                        false),
                cell(row.unregistered() ? "unregistered" : "registered", true, false)));
        writer.write("\r\n");
    }

    private static com.factory.central.logbook.web.dto.LogbookMonitorDtos.LatestReadingRow latestStub(
            ExportReadingRow row) {
        return new com.factory.central.logbook.web.dto.LogbookMonitorDtos.LatestReadingRow(
                row.readingId(),
                null,
                null,
                row.valueText(),
                row.valueNumeric(),
                row.recordedBy(),
                row.recordedAt(),
                null);
    }

    static String cellValueText(String valueText, Double valueNumeric) {
        if (valueText == null) {
            return cell("", true, false);
        }
        if (valueNumeric != null && NUMERIC_VALUE_TEXT.matcher(valueText).matches()) {
            return cell(valueText, false, false);
        }
        return cell(valueText, true, false);
    }

    static String cell(String raw, boolean sanitizeFormula, boolean numericColumn) {
        if (raw == null) {
            raw = "";
        }
        String value = raw;
        if (sanitizeFormula && !numericColumn) {
            value = neutralizeFormula(value);
        }
        return quoteIfNeeded(value);
    }

    static String neutralizeFormula(String value) {
        if (value.isEmpty()) {
            return value;
        }
        char first = value.charAt(0);
        if (first == '=' || first == '+' || first == '-' || first == '@' || first == '\t' || first == '\r') {
            return "'" + value;
        }
        return value;
    }

    static String quoteIfNeeded(String value) {
        if (value.indexOf(',') >= 0
                || value.indexOf('"') >= 0
                || value.indexOf('\r') >= 0
                || value.indexOf('\n') >= 0) {
            return "\"" + value.replace("\"", "\"\"") + "\"";
        }
        return value;
    }

    static String formatDouble(Double value) {
        if (value == null || !Double.isFinite(value)) {
            return "";
        }
        return BigDecimal.valueOf(value).stripTrailingZeros().toPlainString();
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }
}