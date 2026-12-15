package com.factory.central.hmi.ast;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.JsonDeserializer;
import com.fasterxml.jackson.databind.JsonMappingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.module.SimpleModule;
import java.io.IOException;

final class HmiAstJacksonModule extends SimpleModule {

    HmiAstJacksonModule() {
        super("hmi-ast");
        addDeserializer(HmiAnimEffect.class, new HmiAnimEffectDeserializer());
        addDeserializer(HmiAnimRule.class, new HmiAnimRuleDeserializer());
    }

    private static final class HmiAnimEffectDeserializer extends JsonDeserializer<HmiAnimEffect> {
        @Override
        public HmiAnimEffect deserialize(JsonParser parser, DeserializationContext ctxt) throws IOException {
            JsonNode node = parser.getCodec().readTree(parser);
            if (node == null || !node.isObject()) {
                return ctxt.reportInputMismatch(HmiAnimEffect.class, "effect must be an object");
            }
            JsonNode kindNode = node.get("kind");
            if (kindNode == null || kindNode.isNull()) {
                return ctxt.reportInputMismatch(HmiAnimEffect.class, "effect.kind is required");
            }
            HmiEffectKind kind = ctxt.readTreeAsValue(kindNode, HmiEffectKind.class);
            String color = readTextOrNull(node.get("color"));
            Boolean visible = readBooleanOrNull(node.get("visible"));
            return new HmiAnimEffect(kind, color, visible);
        }
    }

    private static final class HmiAnimRuleDeserializer extends JsonDeserializer<HmiAnimRule> {
        @Override
        public HmiAnimRule deserialize(JsonParser parser, DeserializationContext ctxt) throws IOException {
            JsonNode node = parser.getCodec().readTree(parser);
            if (node == null || !node.isObject()) {
                return ctxt.reportInputMismatch(HmiAnimRule.class, "rule must be an object");
            }
            JsonNode opNode = node.get("op");
            JsonNode tagNode = node.get("tagCode");
            JsonNode valueNode = node.get("value");
            JsonNode effectNode = node.get("effect");
            if (opNode == null || opNode.isNull()) {
                return ctxt.reportInputMismatch(HmiAnimRule.class, "rule.op is required");
            }
            if (tagNode == null || tagNode.isNull() || tagNode.asText().isBlank()) {
                return ctxt.reportInputMismatch(HmiAnimRule.class, "rule.tagCode is required");
            }
            if (valueNode == null || valueNode.isNull()) {
                return ctxt.reportInputMismatch(HmiAnimRule.class, "rule.value is required");
            }
            if (effectNode == null || effectNode.isNull()) {
                return ctxt.reportInputMismatch(HmiAnimRule.class, "rule.effect is required");
            }
            HmiCompareOp op = ctxt.readTreeAsValue(opNode, HmiCompareOp.class);
            double value = valueNode.asDouble();
            if (!Double.isFinite(value)) {
                return ctxt.reportInputMismatch(HmiAnimRule.class, "rule.value must be finite");
            }
            Double valueTo = node.has("valueTo") ? readDoubleOrNull(node.get("valueTo")) : null;
            HmiAnimEffect effect = ctxt.readTreeAsValue(effectNode, HmiAnimEffect.class);
            return new HmiAnimRule(op, tagNode.asText(), value, valueTo, effect);
        }
    }

    private static String readTextOrNull(JsonNode node) {
        if (node == null || node.isNull()) {
            return null;
        }
        return node.asText();
    }

    private static Boolean readBooleanOrNull(JsonNode node) {
        if (node == null || node.isNull()) {
            return null;
        }
        return node.asBoolean();
    }

    private static Double readDoubleOrNull(JsonNode node) {
        if (node == null || node.isNull()) {
            return null;
        }
        return node.asDouble();
    }

}