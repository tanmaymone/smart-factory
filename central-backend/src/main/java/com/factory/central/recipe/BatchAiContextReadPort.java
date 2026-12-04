package com.factory.central.recipe;

import com.factory.central.recipe.domain.CqaSpec;
import com.factory.central.recipe.domain.ControlEffect;
import com.factory.central.recipe.domain.FailureModeSpec;
import com.factory.central.recipe.domain.TargetSetpoint;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

public interface BatchAiContextReadPort {

    Optional<BatchAiRunContextView> findBatchRunContext(UUID batchId);

    Optional<LineProcessContextView> findLineProcessProfile(String siteId, String lineId);

    List<TagSemanticsContextView> listTagSemantics(String siteId, String lineId);

    Optional<RecipeAiContextView> findRecipeContext(UUID recipeVersionId);

    Optional<RecipePhaseAiContextView> findPhase(UUID phaseId);

    List<RecentRuleExecutionView> listRecentRuleExecutions(UUID batchRunId, int limit);

    record BatchAiRunContextView(
            UUID batchId,
            String siteId,
            String lineId,
            UUID recipeVersionId,
            String batchCode,
            String status,
            UUID currentPhaseId,
            boolean autoCommandEnabled,
            boolean autoCircuitOpen,
            Map<String, Object> batchContext,
            String notes,
            Instant startedAt) {}

    record LineProcessContextView(
            String processType,
            String unitOperations,
            String utilitiesSummary,
            String vesselConstraints,
            String safetyNotes) {}

    record TagSemanticsContextView(
            String tagCode,
            String equipmentLabel,
            String signalRole,
            List<ControlEffect> controlEffects,
            String operatingNotes) {}

    record RecipeAiContextView(
            UUID recipeVersionId,
            String recipeCode,
            String recipeName,
            int versionNumber,
            String productFamily,
            List<CqaSpec> cqa,
            List<FailureModeSpec> failureModes) {}

    record RecipePhaseAiContextView(
            UUID phaseId,
            String phaseCode,
            String name,
            String phaseObjective,
            String entryCriteria,
            String exitCriteria,
            Integer targetDurationSec,
            Integer maxDurationSec,
            List<TargetSetpoint> targetSetpoints,
            List<String> allowedManipulatedTags) {}

    record RecentRuleExecutionView(
            UUID recipeRuleId,
            String ruleKey,
            String ruleName,
            String executionMode,
            String outcome,
            String detail,
            Instant triggeredAt) {}
}