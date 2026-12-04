package com.factory.central.recipe.service.backtest;

import com.factory.central.ingestion.read.TelemetryWindowReadPort;
import com.factory.central.ingestion.read.TelemetryWindowReadPort.BoundedTelemetryBatch;
import com.factory.central.recipe.RecipeProperties;
import com.factory.central.recipe.domain.BatchPhaseHistoryEntry;
import com.factory.central.recipe.domain.BatchRun;
import com.factory.central.recipe.domain.BatchRunStatus;
import com.factory.central.recipe.domain.Recipe;
import com.factory.central.recipe.domain.RecipeErrorCode;
import com.factory.central.recipe.domain.RecipeException;
import com.factory.central.recipe.domain.RecipePhase;
import com.factory.central.recipe.domain.RecipeRule;
import com.factory.central.recipe.domain.RecipeVersion;
import com.factory.central.recipe.persistence.BatchRunJdbcRepository;
import com.factory.central.recipe.persistence.RecipeJdbcRepository;
import com.factory.central.recipe.persistence.RecipeRuleJdbcRepository;
import com.factory.central.recipe.service.backtest.BatchPhaseAlignmentResolver.AlignmentResult;
import com.factory.central.recipe.signal.DeadbandCompatibilityEvaluator;
import com.factory.central.recipe.signal.RecipeTrackedTagResolver;
import com.factory.central.recipe.web.dto.RecipeDtos.SignalCompatibilityWarningDto;
import com.factory.central.registry.RegistryScopeLookup;
import com.factory.central.registry.RegistryScopeLookup.LineTagInfo;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class RecipeBacktestLoadService {

    public record LoadedBacktestContext(
            RecipeVersion version,
            Recipe recipe,
            List<RecipePhase> targetPhases,
            List<RecipeRule> rules,
            BatchRun batch,
            List<RecipePhase> batchPhases,
            List<BatchPhaseHistoryEntry> phaseHistory,
            Set<String> signalTrackedTagCodes,
            Set<String> queryTagCodes,
            Map<String, LineTagInfo> tagInfoByCode,
            List<SignalCompatibilityWarningDto> deadbandWarnings,
            AlignmentResult phaseAlignment,
            BoundedTelemetryBatch telemetry) {}

    private final RecipeJdbcRepository recipeRepository;
    private final RecipeRuleJdbcRepository ruleRepository;
    private final BatchRunJdbcRepository batchRepository;
    private final RecipeTrackedTagResolver tagResolver;
    private final DeadbandCompatibilityEvaluator deadbandEvaluator;
    private final RegistryScopeLookup scopeLookup;
    private final TelemetryWindowReadPort telemetryReadPort;
    private final RecipeProperties properties;

    public RecipeBacktestLoadService(
            RecipeJdbcRepository recipeRepository,
            RecipeRuleJdbcRepository ruleRepository,
            BatchRunJdbcRepository batchRepository,
            RecipeTrackedTagResolver tagResolver,
            DeadbandCompatibilityEvaluator deadbandEvaluator,
            RegistryScopeLookup scopeLookup,
            TelemetryWindowReadPort telemetryReadPort,
            RecipeProperties properties) {
        this.recipeRepository = recipeRepository;
        this.ruleRepository = ruleRepository;
        this.batchRepository = batchRepository;
        this.tagResolver = tagResolver;
        this.deadbandEvaluator = deadbandEvaluator;
        this.scopeLookup = scopeLookup;
        this.telemetryReadPort = telemetryReadPort;
        this.properties = properties;
    }

    @Transactional(readOnly = true)
    public LoadedBacktestContext load(UUID recipeVersionId, UUID batchRunId) {
        RecipeVersion version = recipeRepository
                .findVersion(recipeVersionId)
                .orElseThrow(() -> new RecipeException(
                        RecipeErrorCode.RECIPE_VERSION_NOT_FOUND, "Recipe version not found", HttpStatus.NOT_FOUND));
        Recipe recipe = recipeRepository
                .findRecipe(version.recipeId())
                .orElseThrow(() -> new RecipeException(
                        RecipeErrorCode.RECIPE_NOT_FOUND, "Recipe not found", HttpStatus.NOT_FOUND));
        BatchRun batch = batchRepository
                .findById(batchRunId)
                .orElseThrow(() ->
                        new RecipeException(RecipeErrorCode.BATCH_RUN_NOT_FOUND, "Batch run not found", HttpStatus.NOT_FOUND));
        if (batch.status() != BatchRunStatus.COMPLETED) {
            throw new RecipeException(
                    RecipeErrorCode.BACKTEST_BATCH_NOT_COMPLETED,
                    "Backtest requires a COMPLETED batch",
                    HttpStatus.CONFLICT);
        }
        if (!recipe.siteId().equals(batch.siteId()) || !recipe.lineId().equals(batch.lineId())) {
            throw new RecipeException(
                    RecipeErrorCode.RECIPE_LINE_MISMATCH,
                    "Recipe site/line does not match batch",
                    HttpStatus.UNPROCESSABLE_ENTITY);
        }
        Instant from = batch.startedAt();
        Instant to = batch.endedAt();
        if (from == null || to == null || to.isBefore(from)) {
            throw new RecipeException(
                    RecipeErrorCode.BACKTEST_INVALID_BATCH_WINDOW,
                    "Batch startedAt/endedAt window is invalid",
                    HttpStatus.UNPROCESSABLE_ENTITY);
        }
        long windowDays = Duration.between(from, to).toDays();
        if (windowDays > properties.getBacktest().getMaxWindowDays()) {
            throw new RecipeException(
                    RecipeErrorCode.BACKTEST_WINDOW_TOO_LARGE,
                    "Batch replay window exceeds configured max window days",
                    HttpStatus.UNPROCESSABLE_ENTITY);
        }
        List<RecipePhase> targetPhases = recipeRepository.listPhases(recipeVersionId);
        List<RecipeRule> rules = ruleRepository.listEnabledForVersion(recipeVersionId);
        List<RecipePhase> batchPhases =
                batch.recipeVersionId().equals(recipeVersionId)
                        ? targetPhases
                        : recipeRepository.listPhases(batch.recipeVersionId());
        List<BatchPhaseHistoryEntry> history = batchRepository.listPhaseHistory(batchRunId);
        var tracked = tagResolver.resolve(recipe.siteId(), recipe.lineId(), targetPhases, rules);
        Set<String> signalTrackedTagCodes = tracked.stream()
                .map(RecipeTrackedTagResolver.TrackedTag::tagCode)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        Set<String> queryTagCodes = new LinkedHashSet<>(signalTrackedTagCodes);
        for (RecipeRule rule : rules) {
            if (rule.action() != null
                    && rule.action().targetTagCode() != null
                    && !rule.action().targetTagCode().isBlank()) {
                queryTagCodes.add(rule.action().targetTagCode().trim());
            }
        }
        Map<String, LineTagInfo> tagInfoByCode = queryTagCodes.stream()
                .map(code -> scopeLookup.findLineTagByCode(recipe.siteId(), recipe.lineId(), code).orElse(null))
                .filter(tag -> tag != null)
                .collect(Collectors.toMap(LineTagInfo::tagCode, t -> t, (a, b) -> a, java.util.LinkedHashMap::new));
        List<SignalCompatibilityWarningDto> warnings =
                deadbandEvaluator.evaluate(recipe.siteId(), recipe.lineId(), targetPhases, rules);
        AlignmentResult alignment = BatchPhaseAlignmentResolver.resolve(
                recipeVersionId, batch.recipeVersionId(), batch, history, targetPhases, batchPhases);
        BoundedTelemetryBatch telemetry = telemetryReadPort.readSamplesOrderedByTime(
                recipe.siteId(),
                recipe.lineId(),
                queryTagCodes,
                from,
                to,
                true,
                properties.getBacktest().getQueryTimeoutMs(),
                properties.getBacktest().getMaxSamples());
        return new LoadedBacktestContext(
                version,
                recipe,
                targetPhases,
                rules,
                batch,
                batchPhases,
                history,
                signalTrackedTagCodes,
                queryTagCodes,
                tagInfoByCode,
                warnings,
                alignment,
                telemetry);
    }
}