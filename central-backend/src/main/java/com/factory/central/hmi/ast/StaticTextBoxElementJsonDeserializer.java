package com.factory.central.hmi.ast;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.JsonDeserializer;
import com.fasterxml.jackson.databind.JsonMappingException;
import com.fasterxml.jackson.databind.JsonNode;
import java.io.IOException;

public final class StaticTextBoxElementJsonDeserializer extends JsonDeserializer<StaticTextBoxElement> {

    @Override
    public StaticTextBoxElement deserialize(JsonParser parser, DeserializationContext ctxt) throws IOException {
        JsonNode node = parser.getCodec().readTree(parser);
        if (node == null || !node.isObject()) {
            throw JsonMappingException.from(parser, "element must be an object");
        }
        HmiAstElementJson json = new HmiAstElementJson(node, ctxt);
        return StaticTextBoxElement.fromJson(
                json.text("type"),
                json.text("id"),
                json.integer("x"),
                json.integer("y"),
                json.integer("width"),
                json.integer("height"),
                json.integer("z"),
                IoFieldElementJsonDeserializer.readClick(parser, node.get("click")),
                json.rules(),
                json.text("groupId"),
                json.text("text"),
                json.integer("fontSizePx"));
    }
}