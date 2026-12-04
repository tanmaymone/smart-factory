package com.factory.central.batchai.llm;

import java.util.List;
import java.util.Map;

public interface BatchSuggestionModelClient {

    ModelSuggestionOutput generate(ModelSuggestionRequest request);

    record ModelSuggestionRequest(
            String systemPrompt,
            String userPrompt,
            boolean diagnosticOnly,
            String modelId,
            String promptVersion) {}

    record ModelSuggestionOutput(
            String summaryText,
            Double confidenceScore,
            List<String> evidenceCited,
            List<ProposedAction> proposedActions,
            String rawJson) {}

    record ProposedAction(
            String tagCode, Object proposedValue, String rationale, String expectedEffect) {}

    record BatchContextPrompt(Map<String, Object> contextSnapshot) {}
}