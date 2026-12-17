package com.factory.central.recipe.shiftread;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface ShiftRecipeWindowPort {

    List<ShiftBatchSummary> summarize(
            String siteId, String lineId, Instant from, Instant toExclusive, int maxBatches, int maxRuleRows);

    record ShiftBatchSummary(
            UUID batchId,
            String batchCode,
            String status,
            String outcomeGrade,
            String phaseCode,
            List<RuleOutcomeCount> ruleOutcomes) {}

    record RuleOutcomeCount(String mode, String outcome, long count) {}
}