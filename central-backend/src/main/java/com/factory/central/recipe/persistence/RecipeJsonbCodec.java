package com.factory.central.recipe.persistence;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.factory.central.recipe.rule.ast.RuleAction;
import com.factory.central.recipe.rule.ast.RuleCondition;
import java.util.Map;
import org.springframework.stereotype.Component;

@Component
public class RecipeJsonbCodec {

    private final ObjectMapper objectMapper;

    public RecipeJsonbCodec(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public String writeCondition(RuleCondition condition) {
        return condition == null ? null : writeJson(condition);
    }

    public RuleCondition readCondition(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readValue(json, RuleCondition.class);
        } catch (JsonProcessingException ex) {
            return null;
        }
    }

    public String writeAction(RuleAction action) {
        return action == null ? null : writeJson(action);
    }

    public RuleAction readAction(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readValue(json, RuleAction.class);
        } catch (JsonProcessingException ex) {
            return null;
        }
    }

    public String writeInputVector(Map<String, Object> vector) {
        return writeJson(vector == null ? Map.of() : vector);
    }

    @SuppressWarnings("unchecked")
    public Map<String, Object> readInputVector(String json) {
        if (json == null || json.isBlank()) {
            return Map.of();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<>() {});
        } catch (JsonProcessingException ex) {
            return Map.of();
        }
    }

    private String writeJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("JSON write failed", ex);
        }
    }
}
