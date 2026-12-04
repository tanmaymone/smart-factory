package com.factory.central.batchai.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.factory.central.batchai.domain.ActionGuardrailStatus;
import com.factory.central.batchai.domain.SuggestionGuardrailStatus;
import com.factory.central.batchai.llm.BatchSuggestionModelClient.ProposedAction;
import com.factory.central.command.ai.CommandGuardrailDryRunPort;
import com.factory.central.command.ai.CommandGuardrailDryRunPort.GuardrailDryRunRequest;
import com.factory.central.command.ai.CommandGuardrailDryRunPort.GuardrailDryRunResult;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;

@Component
public class BatchSuggestionSafetyPreFilter {

    private final CommandGuardrailDryRunPort guardrailDryRunPort;
    private final ObjectMapper objectMapper;

    public BatchSuggestionSafetyPreFilter(CommandGuardrailDryRunPort guardrailDryRunPort, ObjectMapper objectMapper) {
        this.guardrailDryRunPort = guardrailDryRunPort;
        this.objectMapper = objectMapper;
    }

    public FilterResult filter(AssembledBatchContext context, List<ProposedAction> proposedActions) {
        if (context.diagnosticOnly()) {
            return new FilterResult(List.of(), SuggestionGuardrailStatus.DIAGNOSTIC_ONLY);
        }
        if (proposedActions == null || proposedActions.isEmpty()) {
            return new FilterResult(List.of(), SuggestionGuardrailStatus.DIAGNOSTIC_ONLY);
        }
        List<String> allowed = context.allowedManipulatedTagsForPrompt();
        List<FilteredAction> filtered = new ArrayList<>();
        int passed = 0;
        int blocked = 0;
        for (int i = 0; i < proposedActions.size(); i++) {
            ProposedAction action = proposedActions.get(i);
            JsonNode targetNode = objectMapper.valueToTree(action.proposedValue());
            GuardrailDryRunResult result = guardrailDryRunPort.evaluate(new GuardrailDryRunRequest(
                    context.siteId(), context.lineId(), action.tagCode(), targetNode, allowed));
            ActionGuardrailStatus status = result.passed() ? ActionGuardrailStatus.PASSED : ActionGuardrailStatus.BLOCKED_BY_GUARDRAIL;
            if (status == ActionGuardrailStatus.PASSED) {
                passed++;
            } else {
                blocked++;
            }
            filtered.add(new FilteredAction(
                    i,
                    action.tagCode(),
                    action.proposedValue(),
                    context.liveValue(action.tagCode()),
                    context.unit(action.tagCode()),
                    action.rationale(),
                    action.expectedEffect(),
                    status,
                    result.failureCodes() == null ? List.of() : List.copyOf(result.failureCodes()),
                    result.failureDetails() == null ? List.of() : List.copyOf(result.failureDetails())));
        }
        SuggestionGuardrailStatus suggestionStatus;
        if (passed > 0 && blocked > 0) {
            suggestionStatus = SuggestionGuardrailStatus.PARTIAL_BLOCKED;
        } else if (passed > 0) {
            suggestionStatus = SuggestionGuardrailStatus.PASSED;
        } else {
            suggestionStatus = SuggestionGuardrailStatus.BLOCKED_BY_GUARDRAIL;
        }
        return new FilterResult(List.copyOf(filtered), suggestionStatus);
    }

    public record FilterResult(List<FilteredAction> actions, SuggestionGuardrailStatus guardrailStatus) {}

    public record FilteredAction(
            int actionIndex,
            String tagCode,
            Object proposedValue,
            Double currentValue,
            String unit,
            String rationale,
            String expectedEffect,
            ActionGuardrailStatus guardrailStatus,
            List<String> guardrailFailureCodes,
            List<String> guardrailFailureDetails) {}
}