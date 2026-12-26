package com.factory.central.hmi.ast;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.exc.InvalidTypeIdException;
import com.fasterxml.jackson.databind.exc.MismatchedInputException;
import com.fasterxml.jackson.databind.exc.UnrecognizedPropertyException;
import com.factory.central.hmi.domain.HmiErrorCode;
import com.factory.central.hmi.domain.HmiErrorResponse;
import com.factory.central.hmi.domain.HmiException;
import java.util.ArrayList;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

@Component
public class HmiJsonCodec {

    private final ObjectMapper mapper;

    public HmiJsonCodec() {
        this.mapper = new ObjectMapper()
                .registerModule(new HmiAstJacksonModule())
                .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, true)
                .configure(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES, true)
                // Optional record components (e.g. groupId) are omitted from Studio PUT bodies.
                .configure(DeserializationFeature.FAIL_ON_MISSING_CREATOR_PROPERTIES, false);
    }

    public String writeElements(List<HmiElement> elements) {
        try {
            return mapper.writeValueAsString(elements == null ? List.of() : elements);
        } catch (JsonProcessingException ex) {
            throw new HmiException(HmiErrorCode.AST_INVALID, "Failed to serialize elements", HttpStatus.BAD_REQUEST);
        }
    }

    public List<HmiElement> parseElements(JsonNode elementsNode) {
        if (elementsNode == null || elementsNode.isNull()) {
            return List.of();
        }
        if (!elementsNode.isArray()) {
            throw new HmiException(
                    HmiErrorCode.AST_INVALID,
                    "elements must be a JSON array",
                    HttpStatus.BAD_REQUEST,
                    List.of(new HmiErrorResponse.FieldErrorDetail("elements", "must be an array")));
        }
        List<HmiElement> out = new ArrayList<>();
        for (int i = 0; i < elementsNode.size(); i++) {
            JsonNode node = elementsNode.get(i);
            String pathPrefix = "elements[" + i + "]";
            if (node == null || !node.isObject()) {
                throw astInvalid(pathPrefix, "must be an object");
            }
            JsonNode typeNode = node.get("type");
            String typeText = typeNode == null || typeNode.isNull() ? null : typeNode.asText(null);
            if (typeText == null || typeText.isBlank() || !HmiWidgetTypes.KNOWN.contains(typeText)) {
                throw new HmiException(
                        HmiErrorCode.UNKNOWN_WIDGET,
                        "Unknown widget type",
                        HttpStatus.BAD_REQUEST,
                        List.of(new HmiErrorResponse.FieldErrorDetail(pathPrefix + ".type", "unknown widget type")));
            }
            try {
                out.add(mapper.treeToValue(node, HmiElement.class));
            } catch (InvalidTypeIdException ex) {
                String field = resolveInvalidTypeField(pathPrefix, ex);
                if (field.endsWith(".type") && !field.contains(".click.")) {
                    if (HmiWidgetTypes.KNOWN.contains(typeText)) {
                        throw astInvalid(pathPrefix + ".click.type", ex.getOriginalMessage());
                    }
                    throw new HmiException(
                            HmiErrorCode.UNKNOWN_WIDGET,
                            "Unknown widget type",
                            HttpStatus.BAD_REQUEST,
                            List.of(new HmiErrorResponse.FieldErrorDetail(field, "unknown widget type")));
                }
                throw astInvalid(field, ex.getOriginalMessage());
            } catch (UnrecognizedPropertyException ex) {
                throw astInvalid(ex.getPathReference(), "unknown property");
            } catch (MismatchedInputException ex) {
                throw astInvalid(ex.getPathReference(), ex.getOriginalMessage());
            } catch (JsonProcessingException ex) {
                throw astInvalid(pathPrefix, ex.getOriginalMessage());
            }
        }
        return List.copyOf(out);
    }

    public List<HmiElement> readElements(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            JsonNode root = mapper.readTree(json);
            return parseElements(root);
        } catch (JsonProcessingException ex) {
            throw astInvalid("elements", ex.getOriginalMessage());
        }
    }

    private static String resolveInvalidTypeField(String pathPrefix, InvalidTypeIdException ex) {
        String ref = ex.getPathReference();
        if (ref != null && ref.contains("click")) {
            return pathPrefix + ".click.type";
        }
        return pathPrefix + ".type";
    }

    private static HmiException astInvalid(String field, String message) {
        return new HmiException(
                HmiErrorCode.AST_INVALID,
                "Invalid element AST",
                HttpStatus.BAD_REQUEST,
                List.of(new HmiErrorResponse.FieldErrorDetail(field, message == null ? "invalid" : message)));
    }
}