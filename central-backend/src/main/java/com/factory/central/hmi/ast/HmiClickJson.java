package com.factory.central.hmi.ast;

import com.fasterxml.jackson.databind.JsonNode;

final class HmiClickJson {

    private HmiClickJson() {}

    static HmiClick read(JsonNode clickNode) {
        if (clickNode == null || clickNode.isNull()) {
            return new ClickNone();
        }
        String type = clickNode.path("type").asText(null);
        if (type == null || type.isBlank() || "NONE".equals(type)) {
            return ClickNone.fromJson(type);
        }
        return switch (type) {
            case "OPEN_WRITE_MODAL" -> ClickOpenWriteModal.fromJson(
                    type,
                    text(clickNode, "tagCode"),
                    doubleOrNull(clickNode, "presetValue"));
            case "NAVIGATE_SCREEN" -> ClickNavigateScreen.fromJson(type, text(clickNode, "screenCode"));
            case "OPEN_TAG_TREND" -> ClickOpenTagTrend.fromJson(type, text(clickNode, "tagCode"));
            default -> throw new IllegalArgumentException("unknown click type: " + type);
        };
    }

    private static String text(JsonNode node, String field) {
        JsonNode value = node.get(field);
        return value == null || value.isNull() ? null : value.asText();
    }

    private static Double doubleOrNull(JsonNode node, String field) {
        JsonNode value = node.get(field);
        if (value == null || value.isNull()) {
            return null;
        }
        return value.asDouble();
    }
}