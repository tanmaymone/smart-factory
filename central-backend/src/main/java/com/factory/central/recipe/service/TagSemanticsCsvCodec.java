package com.factory.central.recipe.service;

import com.factory.central.recipe.domain.RecipeErrorCode;
import com.factory.central.recipe.domain.RecipeException;
import com.factory.central.recipe.web.dto.ProcessContextDtos.ControlEffectDto;
import com.factory.central.recipe.web.dto.ProcessContextDtos.TagSemanticsImportRowRequest;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

@Component
public class TagSemanticsCsvCodec {

    static final String[] HEADERS = {
        "tag_code",
        "equipment_business_id",
        "equipment_id",
        "equipment_label",
        "signal_role",
        "control_effects_json",
        "operating_notes"
    };

    private final ObjectMapper objectMapper;

    public TagSemanticsCsvCodec(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public List<ParsedRow> parse(String csvText) {
        List<TagSemanticsCsvLexer.RawRecord> records;
        try {
            records = TagSemanticsCsvLexer.splitRecords(csvText);
        } catch (TagSemanticsCsvLexer.ParseFailure ex) {
            throw new RecipeException(
                    RecipeErrorCode.SEMANTICS_IMPORT_INVALID_CSV, ex.getMessage(), HttpStatus.BAD_REQUEST);
        }
        if (records.isEmpty()) {
            throw new RecipeException(
                    RecipeErrorCode.SEMANTICS_IMPORT_INVALID_CSV, "CSV is empty", HttpStatus.BAD_REQUEST);
        }
        Map<String, Integer> headerIndex = mapHeader(records.get(0).fields());
        List<ParsedRow> out = new ArrayList<>();
        for (int i = 1; i < records.size(); i++) {
            List<String> fields = records.get(i).fields();
            if (fields.stream().allMatch(f -> f == null || f.isBlank())) {
                continue;
            }
            out.add(parseRow(i + 1, fields, headerIndex));
        }
        return out;
    }

    public byte[] exportCsv(List<ExportRow> rows) throws IOException {
        StringWriter writer = new StringWriter();
        writer.write('\ufeff');
        writer.write(String.join(",", HEADERS));
        writer.write("\r\n");
        for (ExportRow row : rows) {
            writer.write(String.join(
                    ",",
                    cell(row.tagCode()),
                    cell(row.equipmentBusinessId()),
                    cell(row.equipmentId()),
                    cell(row.equipmentLabel()),
                    cell(row.signalRole()),
                    cell(row.controlEffectsJson()),
                    cell(neutralizeFormula(row.operatingNotes()))));
            writer.write("\r\n");
        }
        return writer.toString().getBytes(StandardCharsets.UTF_8);
    }

    private ParsedRow parseRow(int sourceLine, List<String> fields, Map<String, Integer> header) {
        TagSemanticsImportRowRequest req = new TagSemanticsImportRowRequest(
                field(fields, header, "tag_code"),
                parseEquipmentId(field(fields, header, "equipment_id")),
                field(fields, header, "equipment_business_id"),
                field(fields, header, "equipment_label"),
                field(fields, header, "signal_role"),
                readEffects(field(fields, header, "control_effects_json")),
                field(fields, header, "operating_notes"));
        return new ParsedRow(sourceLine, req);
    }

    private List<ControlEffectDto> readEffects(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<>() {});
        } catch (Exception ex) {
            return List.of();
        }
    }

    private static UUID parseEquipmentId(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        return UUID.fromString(raw.trim());
    }

    private static String field(List<String> fields, Map<String, Integer> header, String name) {
        Integer idx = header.get(name);
        if (idx == null || idx >= fields.size()) {
            return null;
        }
        String v = fields.get(idx);
        return v == null ? null : v.trim();
    }

    private static Map<String, Integer> mapHeader(List<String> headerFields) {
        Map<String, Integer> map = new HashMap<>();
        for (int i = 0; i < headerFields.size(); i++) {
            String normalized = headerFields.get(i) == null
                    ? ""
                    : headerFields.get(i).trim().toLowerCase(Locale.ROOT);
            if (!normalized.isBlank()) {
                map.putIfAbsent(normalized, i);
            }
        }
        for (String required : HEADERS) {
            if (!map.containsKey(required)) {
                throw new RecipeException(
                        RecipeErrorCode.SEMANTICS_IMPORT_INVALID_CSV,
                        "Missing CSV header: " + required,
                        HttpStatus.BAD_REQUEST);
            }
        }
        return map;
    }

    static String neutralizeFormula(String value) {
        if (value == null || value.isEmpty()) {
            return value;
        }
        char first = value.charAt(0);
        if (first == '='
                || first == '+'
                || first == '-'
                || first == '@'
                || first == '\t'
                || first == '\r') {
            return "'" + value;
        }
        return value;
    }

    private static String cell(String value) {
        if (value == null || value.isEmpty()) {
            return "";
        }
        boolean quote = value.contains(",") || value.contains("\"") || value.contains("\r") || value.contains("\n");
        String escaped = value.replace("\"", "\"\"");
        return quote ? "\"" + escaped + "\"" : escaped;
    }

    public record ParsedRow(int sourceLine, TagSemanticsImportRowRequest request) {}

    public record ExportRow(
            String tagCode,
            String equipmentBusinessId,
            String equipmentId,
            String equipmentLabel,
            String signalRole,
            String controlEffectsJson,
            String operatingNotes) {}
}