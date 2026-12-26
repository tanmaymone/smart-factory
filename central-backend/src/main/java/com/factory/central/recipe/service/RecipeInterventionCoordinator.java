package com.factory.central.recipe.service;

import com.factory.central.recipe.RecipeIdGenerator;
import com.factory.central.recipe.RecipeMetrics;
import com.factory.central.recipe.RecipeProperties;
import com.factory.central.recipe.domain.Recipe;
import com.factory.central.recipe.domain.RecipeExecutionLog;
import com.factory.central.recipe.domain.RecipeExecutionOutcome;
import com.factory.central.recipe.persistence.RecipeExecutionLogJdbcRepository;
import com.factory.central.recipe.persistence.RecipeJdbcRepository;
import com.factory.central.stream.RecipeStreamEvent;
import com.factory.central.stream.RecipeStreamSink;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.UUID;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Service
public class RecipeInterventionCoordinator {

    private final RecipeJdbcRepository recipeRepository;
    private final RecipeExecutionLogJdbcRepository executionLogRepository;
    private final RecipeProperties properties;
    private final RecipeStreamSink recipeStreamSink;
    private final RecipeIdGenerator idGenerator;
    private final Clock clock;
    private final RecipeMetrics recipeMetrics;

    public RecipeInterventionCoordinator(
            RecipeJdbcRepository recipeRepository,
            RecipeExecutionLogJdbcRepository executionLogRepository,
            RecipeProperties properties,
            @Lazy RecipeStreamSink recipeStreamSink,
            RecipeIdGenerator idGenerator,
            Clock clock,
            RecipeMetrics recipeMetrics) {
        this.recipeRepository = recipeRepository;
        this.executionLogRepository = executionLogRepository;
        this.properties = properties;
        this.recipeStreamSink = recipeStreamSink;
        this.idGenerator = idGenerator;
        this.clock = clock;
        this.recipeMetrics = recipeMetrics;
    }

    /**
     * @return true when the consecutive-failure threshold was reached and an intervention was recorded
     */
    @Transactional
    public boolean recordAutoFailureAndMaybeNotify(
            Recipe recipe, UUID recipeVersionId, long liveEpoch, UUID commandId, String detail) {
        recipeRepository.incrementFailures(recipe.id());
        Recipe updated = recipeRepository.findRecipe(recipe.id()).orElse(recipe);
        if (updated.consecutiveAutoFailures() < properties.getRule().getCircuitBreakerThreshold()) {
            return false;
        }
        Instant now = clock.instant().truncatedTo(ChronoUnit.MICROS);
        recipeRepository.resetFailures(recipe.id());
        executionLogRepository.insert(new RecipeExecutionLog(
                idGenerator.newId(),
                recipe.id(),
                recipeVersionId,
                liveEpoch,
                recipe.siteId(),
                recipe.lineId(),
                now,
                Map.of(),
                RecipeExecutionOutcome.INTERVENTION_REQUIRED,
                detail,
                null));
        recipeMetrics.recordAutoCircuitTrip(recipe.siteId(), recipe.lineId());
        String message = detail == null || detail.isBlank() ? "Repeated command failures" : detail.trim();
        afterCommit(() -> recipeStreamSink.publishRecipeEvent(RecipeStreamEvent.interventionRequired(
                recipe.siteId(),
                recipe.lineId(),
                recipe.id(),
                recipeVersionId,
                recipe.code(),
                message)));
        return true;
    }

    private static void afterCommit(Runnable action) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    action.run();
                }
            });
            return;
        }
        action.run();
    }
}