package com.factory.central.recipe.web.dto;

import com.factory.central.recipe.domain.RecipeVersionStatus;
import com.factory.central.recipe.domain.RuleExecutionMode;
import com.factory.central.recipe.web.dto.RecipeDtos.SignalCompatibilityWarningDto;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class RecipeBacktestDtos {

    private RecipeBacktestDtos() {}

    public record RecipeBacktestResponse(
            UUID recipeVersionId,
            UUID recipeId,
            String recipeCode,
            int versionNumber,
            RecipeVersionStatus versionStatus,
            UUID batchRunId,
            String batchCode,
            UUID batchRecipeVersionId,
            String siteId,
            String lineId,
            RuleExecutionMode effectiveExecutionMode,
            BacktestReplayWindowDto window,
            List<BacktestPhaseAlignmentDto> phaseAlignment,
            List<SignalCompatibilityWarningDto> deadbandWarnings,
            List<BacktestRuleSummaryDto> ruleSummaries,
            List<BacktestTriggerEventDto> triggers) {}

    public record BacktestReplayWindowDto(
            Instant from,
            Instant to,
            long samplesScanned,
            long samplesEvaluated,
            long samplesResetOrSkipped,
            boolean truncated,
            int maxSamplesCap,
            long totalTriggers,
            boolean triggerEventsTruncated) {}

    public record BacktestPhaseAlignmentDto(
            UUID historicalPhaseId,
            String historicalPhaseCode,
            UUID targetPhaseId,
            String targetPhaseCode,
            String matchStrategy,
            Instant from,
            Instant to) {}

    public record BacktestRuleSummaryDto(
            UUID recipeRuleId,
            String ruleKey,
            String ruleName,
            String phaseCode,
            RuleExecutionMode configuredExecutionMode,
            long triggerCount,
            long gateWarningCount) {}

    public record BacktestTriggerEventDto(
            Instant eventTimestamp,
            UUID phaseId,
            String phaseCode,
            UUID recipeRuleId,
            String ruleKey,
            RuleExecutionMode configuredExecutionMode,
            RuleExecutionMode effectiveExecutionMode,
            BacktestInputVectorDto inputVector,
            BacktestSimulatedActionDto simulatedAction,
            List<String> simulatedGateNotes) {}

    public record BacktestInputVectorDto(
            String triggerTag,
            Double triggerValue,
            String quality,
            Double filteredValue,
            Double d1,
            Double d2,
            Double r2,
            int sampleCount) {}

    public record BacktestSimulatedActionDto(
            String targetTagCode,
            String calculationMode,
            String simulatedTargetValue,
            Double simulatedDelta,
            String alertSeverity,
            String alertMessage) {}
}