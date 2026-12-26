package com.factory.central.hmi.ast;

import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.JsonNode;
import java.io.IOException;
import java.util.List;

final class HmiAstElementJson {

    private final JsonNode node;
    private final DeserializationContext ctxt;

    HmiAstElementJson(JsonNode node, DeserializationContext ctxt) {
        this.node = node;
        this.ctxt = ctxt;
    }

    String text(String field) {
        JsonNode value = node.get(field);
        return value == null || value.isNull() ? null : value.asText();
    }

    Integer integer(String field) {
        JsonNode value = node.get(field);
        if (value == null || value.isNull()) {
            return null;
        }
        return value.asInt();
    }

    Boolean bool(String field) {
        JsonNode value = node.get(field);
        if (value == null || value.isNull()) {
            return null;
        }
        return value.asBoolean();
    }

    <T> T object(String field, Class<T> type) throws IOException {
        JsonNode value = node.get(field);
        if (value == null || value.isNull()) {
            return null;
        }
        return ctxt.readTreeAsValue(value, type);
    }

    List<HmiAnimRule> rules() throws IOException {
        JsonNode value = node.get("rules");
        if (value == null || value.isNull()) {
            return null;
        }
        return ctxt.readTreeAsValue(
                value, ctxt.getTypeFactory().constructCollectionType(List.class, HmiAnimRule.class));
    }
}