package com.factory.central.batchai.llm;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.factory.central.batchai.BatchAiProperties;
import com.factory.central.batchai.llm.BatchSuggestionModelClient.ProposedAction;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import org.springframework.stereotype.Component;

@Component
public class BatchSuggestionOutputParser {

    private final ObjectMapper objectMapper;
    private final BatchAiProperties properties;

    public BatchSuggestionOutputParser(ObjectMapper objectMapper, BatchAiProperties properties) {
        this.objectMapper = objectMapper;
        this.properties = properties;
    }

    public BatchSuggestionModelClient.ModelSuggestionOutput parse(String content, boolean diagnosticOnly) {
        JsonNode root;
        try {
            root = objectMapper.readTree(content);
        } catch (Exception ex) {
            throw new ModelClientException(ModelClientException.Reason.MALFORMED_OUTPUT, "Response is not valid JSON");
        }
        if (root == null || !root.isObject()) {
            throw new ModelClientException(ModelClientException.Reason.MALFORMED_OUTPUT, "Response root must be an object");
        }
        String summary = text(root.get("summaryText"));
        if (summary == null || summary.isBlank()) {
            throw new ModelClientException(ModelClientException.Reason.MALFORMED_OUTPUT, "summaryText is required");
        }
        Double confidence = readConfidence(root.get("confidenceScore"));
        List<String> evidence = readStringArray(root.get("evidenceCited"));
        List<ProposedAction> actions = readActions(root.get("proposedActions"));
        int maxActions = properties.getSuggestions().getMaxProposedActions();
        if (actions.size() > maxActions) {
            throw new ModelClientException(
                    ModelClientException.Reason.MALFORMED_OUTPUT, "proposedActions exceeds max of " + maxActions);
        }
        if (diagnosticOnly && !actions.isEmpty()) {
            actions = List.of();
        }
        return new BatchSuggestionModelClient.ModelSuggestionOutput(
                summary.trim(), confidence, evidence, actions, content);
    }

    private static Double readConfidence(JsonNode node) {
        if (node == null || node.isNull()) {
            return null;
        }
        if (!node.isNumber()) {
            throw new ModelClientException(
                    ModelClientException.Reason.MALFORMED_OUTPUT, "confidenceScore must be a number");
        }
        double value = node.asDouble();
        if (!Double.isFinite(value) || value < 0.0 || value > 1.0) {
            throw new ModelClientException(
                    ModelClientException.Reason.MALFORMED_OUTPUT, "confidenceScore must be in [0,1]");
        }
        return value;
    }

    private List<String> readStringArray(JsonNode node) {
        if (node == null || node.isNull()) {
            return List.of();
        }
        if (!node.isArray()) {
            throw new ModelClientException(ModelClientException.Reason.MALFORMED_OUTPUT, "evidenceCited must be an array");
        }
        List<String> values = new ArrayList<>();
        for (JsonNode item : node) {
            if (item != null && item.isTextual()) {
                String text = item.asText().trim();
                if (!text.isEmpty()) {
                    values.add(text);
                }
            }
        }
        return List.copyOf(values);
    }

    private List<ProposedAction> readActions(JsonNode node) {
        if (node == null || node.isNull()) {
            return List.of();
        }
        if (!node.isArray()) {
            throw new ModelClientException(
                    ModelClientException.Reason.MALFORMED_OUTPUT, "proposedActions must be an array");
        }
        List<ProposedAction> actions = new ArrayList<>();
        Iterator<JsonNode> it = node.elements();
        while (it.hasNext()) {
            JsonNode action = it.next();
            if (action == null || !action.isObject()) {
                throw new ModelClientException(
                        ModelClientException.Reason.MALFORMED_OUTPUT, "proposedActions entries must be objects");
            }
            String tagCode = text(action.get("tagCode"));
            if (tagCode == null || tagCode.isBlank()) {
                throw new ModelClientException(
                        ModelClientException.Reason.MALFORMED_OUTPUT, "proposedActions.tagCode is required");
            }
            JsonNode valueNode = action.get("proposedValue");
            if (valueNode == null || valueNode.isNull()) {
                throw new ModelClientException(
                        ModelClientException.Reason.MALFORMED_OUTPUT, "proposedActions.proposedValue is required");
            }
            if (valueNode.isNumber() && !Double.isFinite(valueNode.asDouble())) {
                throw new ModelClientException(
                        ModelClientException.Reason.MALFORMED_OUTPUT, "proposedValue must be finite");
            }
            String rationale = text(action.get("rationale"));
            String expectedEffect = text(action.get("expectedEffect"));
            Object proposedValue = objectMapper.convertValue(valueNode, Object.class);
            actions.add(new ProposedAction(tagCode.trim(), proposedValue, rationale, expectedEffect));
        }
        return List.copyOf(actions);
    }

    private static String text(JsonNode node) {
        if (node == null || node.isNull()) {
            return null;
        }
        return node.isTextual() ? node.asText() : node.asText(null);
    }
}