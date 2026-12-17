package com.factory.central.shiftreport.llm;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.factory.central.shiftreport.ShiftReportDtos.AnomalyItem;
import com.factory.central.shiftreport.ShiftReportDtos.ShiftReportAiSummary;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;

@Component
public class ShiftReportLlmParser {

    private final ObjectMapper objectMapper;

    public ShiftReportLlmParser(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public ShiftReportAiSummary parse(String json) throws Exception {
        JsonNode root = objectMapper.readTree(json);
        if (!root.isObject()) {
            throw new IllegalArgumentException("root not object");
        }
        String summary = text(root, "executiveSummary");
        if (summary == null || summary.isBlank() || summary.length() > 1200) {
            throw new IllegalArgumentException("executiveSummary invalid");
        }
        List<String> highlights = stringList(root.path("highlights"), 8);
        List<AnomalyItem> anomalies = new ArrayList<>();
        if (root.path("anomalies").isArray()) {
            int n = 0;
            for (JsonNode a : root.path("anomalies")) {
                if (n++ >= 8) {
                    break;
                }
                String statement = text(a, "statement");
                if (statement == null || statement.isBlank()) {
                    throw new IllegalArgumentException("anomaly statement");
                }
                anomalies.add(new AnomalyItem(statement, stringList(a.path("evidenceKeys"), 6)));
            }
        }
        List<String> watch = stringList(root.path("handoffWatchItems"), 8);
        String disclaimer = text(root, "disclaimer");
        if (disclaimer == null || disclaimer.isBlank()) {
            throw new IllegalArgumentException("disclaimer");
        }
        Double confidence = null;
        if (root.has("confidence") && root.path("confidence").isNumber()) {
            confidence = root.path("confidence").asDouble();
            if (confidence < 0 || confidence > 1) {
                throw new IllegalArgumentException("confidence range");
            }
        }
        return new ShiftReportAiSummary(summary, highlights, anomalies, watch, disclaimer, confidence);
    }

    private static String text(JsonNode node, String field) {
        JsonNode v = node.path(field);
        return v.isTextual() ? v.asText() : null;
    }

    private static List<String> stringList(JsonNode arr, int max) {
        if (!arr.isArray()) {
            return List.of();
        }
        List<String> out = new ArrayList<>();
        for (JsonNode n : arr) {
            if (out.size() >= max) {
                break;
            }
            if (n.isTextual() && !n.asText().isBlank()) {
                out.add(n.asText());
            }
        }
        return List.copyOf(out);
    }
}