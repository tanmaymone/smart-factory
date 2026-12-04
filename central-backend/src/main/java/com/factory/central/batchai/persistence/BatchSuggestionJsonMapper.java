package com.factory.central.batchai.persistence;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.factory.central.batchai.domain.BatchAiErrorCode;
import com.factory.central.batchai.domain.BatchAiException;
import com.factory.central.batchai.domain.SuggestionDismissalReason;
import com.factory.central.batchai.service.BatchSuggestionSafetyPreFilter.FilteredAction;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

@Component
public class BatchSuggestionJsonMapper {

    private static final TypeReference<List<String>> STRING_LIST = new TypeReference<>() {};
    private static final TypeReference<List<FilteredAction>> ACTION_LIST = new TypeReference<>() {};
    private static final TypeReference<Map<String, Object>> OBJECT_MAP = new TypeReference<>() {};

    private final ObjectMapper objectMapper;

    public BatchSuggestionJsonMapper(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public String writeContextSnapshot(Map<String, Object> snapshot) {
        return write(snapshot);
    }

    public Map<String, Object> readContextSnapshot(String json) {
        try {
            return objectMapper.readValue(json, OBJECT_MAP);
        } catch (JsonProcessingException ex) {
            throw corrupt("context_snapshot_jsonb", ex);
        }
    }

    public String writeEvidenceCited(List<String> evidence) {
        return write(evidence == null ? List.of() : evidence);
    }

    public List<String> readEvidenceCited(String json) {
        try {
            return objectMapper.readValue(json, STRING_LIST);
        } catch (JsonProcessingException ex) {
            throw corrupt("evidence_cited_jsonb", ex);
        }
    }

    public String writeProposedActions(List<FilteredAction> actions) {
        return write(actions == null ? List.of() : actions);
    }

    public List<FilteredAction> readProposedActions(String json) {
        try {
            return objectMapper.readValue(json, ACTION_LIST);
        } catch (JsonProcessingException ex) {
            throw corrupt("proposed_actions_jsonb", ex);
        }
    }

    public String write(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException ex) {
            throw new BatchAiException(
                    BatchAiErrorCode.VALIDATION_FAILED, "Failed to serialize suggestion JSON", HttpStatus.BAD_REQUEST);
        }
    }

    public static SuggestionDismissalReason parseDismissalReason(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return SuggestionDismissalReason.valueOf(value.trim());
    }

    private BatchAiException corrupt(String field, Exception ex) {
        return new BatchAiException(
                BatchAiErrorCode.VALIDATION_FAILED,
                "Corrupt " + field + " on stored suggestion",
                HttpStatus.INTERNAL_SERVER_ERROR);
    }
}