package com.factory.central.command.ai;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;

public interface CommandGuardrailDryRunPort {

    GuardrailDryRunResult evaluate(GuardrailDryRunRequest request);

    record GuardrailDryRunRequest(
            String siteId,
            String lineId,
            String tagCode,
            JsonNode targetValue,
            List<String> allowedManipulatedTags) {}

    record GuardrailDryRunResult(List<String> failureCodes, List<String> failureDetails) {

        public boolean passed() {
            return failureCodes == null || failureCodes.isEmpty();
        }
    }
}