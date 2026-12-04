package com.factory.central.batchai.service;

import com.factory.central.batchai.persistence.AiBatchSuggestionRow;
import com.factory.central.batchai.persistence.BatchSuggestionJsonMapper;
import com.factory.central.batchai.service.BatchSuggestionSafetyPreFilter.FilteredAction;
import com.factory.central.batchai.web.dto.BatchSuggestionDtos.AiBatchSuggestionResponse;
import com.factory.central.batchai.web.dto.BatchSuggestionDtos.ProposedActionDto;
import java.util.List;
import org.springframework.stereotype.Component;

@Component
public class BatchSuggestionResponseMapper {

    private final BatchSuggestionJsonMapper jsonMapper;

    public BatchSuggestionResponseMapper(BatchSuggestionJsonMapper jsonMapper) {
        this.jsonMapper = jsonMapper;
    }

    public AiBatchSuggestionResponse toResponse(AiBatchSuggestionRow row) {
        List<FilteredAction> actions = jsonMapper.readProposedActions(row.proposedActionsJson());
        List<ProposedActionDto> proposed = actions.stream().map(this::toActionDto).toList();
        return new AiBatchSuggestionResponse(
                row.id(),
                row.batchRunId(),
                row.phaseId(),
                row.siteId(),
                row.lineId(),
                row.triggerType(),
                row.modelId(),
                row.promptVersion(),
                row.diagnosticOnly(),
                row.summaryText(),
                row.confidenceScore(),
                jsonMapper.readEvidenceCited(row.evidenceCitedJson()),
                proposed,
                row.guardrailStatus(),
                row.status(),
                row.expiresAt(),
                row.createdAt(),
                row.commandId(),
                row.reviewedBy(),
                row.reviewedAt(),
                row.dismissalReason(),
                row.reviewNote());
    }

    private ProposedActionDto toActionDto(FilteredAction action) {
        return new ProposedActionDto(
                action.actionIndex(),
                action.tagCode(),
                action.proposedValue(),
                action.currentValue(),
                action.unit(),
                action.rationale(),
                action.expectedEffect(),
                action.guardrailStatus(),
                action.guardrailFailureCodes(),
                action.guardrailFailureDetails());
    }
}