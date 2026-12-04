package com.factory.central.recipe.service;

import com.factory.central.recipe.BatchAiContextReadPort;
import com.factory.central.recipe.domain.Recipe;
import com.factory.central.recipe.domain.RecipePhase;
import com.factory.central.recipe.domain.RecipeRule;
import com.factory.central.recipe.domain.RecipeVersion;
import com.factory.central.recipe.persistence.BatchRunJdbcRepository;
import com.factory.central.recipe.persistence.LineProcessProfileJdbcRepository;
import com.factory.central.recipe.persistence.RecipeJdbcRepository;
import com.factory.central.recipe.persistence.RecipeRuleExecutionLogJdbcRepository;
import com.factory.central.recipe.persistence.RecipeRuleJdbcRepository;
import com.factory.central.recipe.persistence.TagProcessSemanticsJdbcRepository;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class BatchAiContextReadAdapter implements BatchAiContextReadPort {

    private final BatchRunJdbcRepository batchRepository;
    private final LineProcessProfileJdbcRepository lineProfileRepository;
    private final TagProcessSemanticsJdbcRepository semanticsRepository;
    private final RecipeJdbcRepository recipeRepository;
    private final RecipeRuleExecutionLogJdbcRepository executionLogRepository;
    private final RecipeRuleJdbcRepository ruleRepository;

    public BatchAiContextReadAdapter(
            BatchRunJdbcRepository batchRepository,
            LineProcessProfileJdbcRepository lineProfileRepository,
            TagProcessSemanticsJdbcRepository semanticsRepository,
            RecipeJdbcRepository recipeRepository,
            RecipeRuleExecutionLogJdbcRepository executionLogRepository,
            RecipeRuleJdbcRepository ruleRepository) {
        this.batchRepository = batchRepository;
        this.lineProfileRepository = lineProfileRepository;
        this.semanticsRepository = semanticsRepository;
        this.recipeRepository = recipeRepository;
        this.executionLogRepository = executionLogRepository;
        this.ruleRepository = ruleRepository;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<BatchAiRunContextView> findBatchRunContext(UUID batchId) {
        return batchRepository.findById(batchId).map(b -> new BatchAiRunContextView(
                b.id(),
                b.siteId(),
                b.lineId(),
                b.recipeVersionId(),
                b.batchCode(),
                b.status().name(),
                b.currentPhaseId(),
                b.autoCommandEnabled(),
                b.autoCircuitOpen(),
                b.batchContext() == null ? Map.of() : b.batchContext(),
                b.notes(),
                b.startedAt()));
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<LineProcessContextView> findLineProcessProfile(String siteId, String lineId) {
        return lineProfileRepository.find(siteId, lineId).map(p -> new LineProcessContextView(
                p.processType(),
                p.unitOperations(),
                p.utilitiesSummary(),
                p.vesselConstraints(),
                p.safetyNotes()));
    }

    @Override
    @Transactional(readOnly = true)
    public List<TagSemanticsContextView> listTagSemantics(String siteId, String lineId) {
        return semanticsRepository.listByLine(siteId, lineId).stream()
                .map(s -> new TagSemanticsContextView(
                        s.tagCode(),
                        s.equipmentLabel(),
                        s.signalRole() == null ? null : s.signalRole().name(),
                        s.controlEffects() == null ? List.of() : s.controlEffects(),
                        s.operatingNotes()))
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<RecipeAiContextView> findRecipeContext(UUID recipeVersionId) {
        Optional<RecipeVersion> versionOpt = recipeRepository.findVersion(recipeVersionId);
        if (versionOpt.isEmpty()) {
            return Optional.empty();
        }
        RecipeVersion version = versionOpt.get();
        Optional<Recipe> recipeOpt = recipeRepository.findRecipe(version.recipeId());
        if (recipeOpt.isEmpty()) {
            return Optional.empty();
        }
        Recipe recipe = recipeOpt.get();
        return Optional.of(new RecipeAiContextView(
                version.id(),
                recipe.code(),
                recipe.name(),
                version.versionNumber(),
                version.productFamily(),
                version.cqa() == null ? List.of() : version.cqa(),
                version.failureModes() == null ? List.of() : version.failureModes()));
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<RecipePhaseAiContextView> findPhase(UUID phaseId) {
        return recipeRepository.findPhase(phaseId).map(BatchAiContextReadAdapter::toPhaseView);
    }

    @Override
    @Transactional(readOnly = true)
    public List<RecentRuleExecutionView> listRecentRuleExecutions(UUID batchRunId, int limit) {
        int size = Math.max(1, Math.min(limit, 100));
        return executionLogRepository.listByBatch(batchRunId, null, null, 0, size).stream()
                .map(log -> {
                    String ruleKey = "";
                    String ruleName = "";
                    Optional<RecipeRule> rule = ruleRepository.findById(log.recipeRuleId());
                    if (rule.isPresent()) {
                        ruleKey = rule.get().ruleKey();
                        ruleName = rule.get().name();
                    }
                    return new RecentRuleExecutionView(
                            log.recipeRuleId(),
                            ruleKey,
                            ruleName,
                            log.executionMode().name(),
                            log.outcome().name(),
                            log.detail(),
                            log.triggeredAt());
                })
                .toList();
    }

    private static RecipePhaseAiContextView toPhaseView(RecipePhase p) {
        return new RecipePhaseAiContextView(
                p.id(),
                p.phaseCode(),
                p.name(),
                p.phaseObjective(),
                p.entryCriteria(),
                p.exitCriteria(),
                p.targetDurationSec(),
                p.maxDurationSec(),
                p.targetSetpoints() == null ? List.of() : p.targetSetpoints(),
                p.allowedManipulatedTags() == null ? List.of() : p.allowedManipulatedTags());
    }
}