package com.factory.central.batchai.service;

import com.factory.central.batchai.domain.SuggestionTriggerType;
import com.factory.central.batchai.web.dto.BatchSuggestionDtos.MissingMetadataItem;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public record AssembledBatchContext(
        UUID batchRunId,
        UUID recipeVersionId,
        UUID phaseId,
        String siteId,
        String lineId,
        SuggestionTriggerType triggerType,
        boolean diagnosticOnly,
        List<String> allowedManipulatedTagsForPrompt,
        Map<String, Object> contextSnapshot,
        Map<String, Double> liveNumericByTag,
        Map<String, String> unitByTag,
        List<MissingMetadataItem> missingMetadata,
        Instant assembledAt) {

    Double liveValue(String tagCode) {
        return liveNumericByTag == null ? null : liveNumericByTag.get(tagCode);
    }

    String unit(String tagCode) {
        return unitByTag == null ? null : unitByTag.get(tagCode);
    }
}