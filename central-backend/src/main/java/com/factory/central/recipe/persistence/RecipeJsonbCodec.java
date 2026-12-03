package com.factory.central.recipe.persistence;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.factory.central.recipe.domain.ControlEffect;
import com.factory.central.recipe.domain.CqaSpec;
import com.factory.central.recipe.domain.FailureModeSpec;
import com.factory.central.recipe.domain.TargetSetpoint;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

@Component
public class RecipeJsonbCodec {

    private final ObjectMapper objectMapper;

    public RecipeJsonbCodec(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public String writeControlEffects(List<ControlEffect> value) {
        return writeJson(value);
    }

    public List<ControlEffect> readControlEffects(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<>() {});
        } catch (JsonProcessingException ex) {
            return List.of();
        }
    }

    public String writeCqa(List<CqaSpec> value) {
        return writeJson(value);
    }

    public List<CqaSpec> readCqa(String json) {
        return readList(json, new TypeReference<>() {});
    }

    public String writeFailureModes(List<FailureModeSpec> value) {
        return writeJson(value);
    }

    public List<FailureModeSpec> readFailureModes(String json) {
        return readList(json, new TypeReference<>() {});
    }

    public String writeSetpoints(List<TargetSetpoint> value) {
        return writeJson(value);
    }

    public List<TargetSetpoint> readSetpoints(String json) {
        return readList(json, new TypeReference<>() {});
    }

    public String writeBatchContext(Map<String, Object> value) {
        return writeJson(value == null ? Map.of() : value);
    }

    @SuppressWarnings("unchecked")
    public Map<String, Object> readBatchContext(String json) {
        if (json == null || json.isBlank()) {
            return Map.of();
        }
        try {
            return objectMapper.readValue(json, Map.class);
        } catch (JsonProcessingException ex) {
            return Map.of();
        }
    }

    public String[] toPgTextArray(List<String> tags) {
        if (tags == null || tags.isEmpty()) {
            return new String[0];
        }
        return tags.toArray(String[]::new);
    }

    public List<String> fromPgTextArray(String[] tags) {
        if (tags == null || tags.length == 0) {
            return List.of();
        }
        return List.of(tags);
    }

    private String writeJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value == null ? List.of() : value);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("JSON write failed", ex);
        }
    }

    private <T> List<T> readList(String json, TypeReference<List<T>> type) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return objectMapper.readValue(json, type);
        } catch (JsonProcessingException ex) {
            return List.of();
        }
    }
}