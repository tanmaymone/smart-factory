package com.factory.central.recipe.service;

import com.factory.central.command.CommandOutcomeEvent;
import com.factory.central.command.CommandOutcomeListener;
import com.factory.central.command.CommandStatus;
import com.factory.central.recipe.RecipeIdGenerator;
import com.factory.central.recipe.RecipeMetrics;
import com.factory.central.recipe.RecipeProperties;
import com.factory.central.recipe.domain.Recipe;
import com.factory.central.recipe.domain.RecipeExecutionLog;
import com.factory.central.recipe.domain.RecipeExecutionOutcome;
import com.factory.central.recipe.persistence.RecipeExecutionLogJdbcRepository;
import com.factory.central.recipe.persistence.RecipeJdbcRepository;
import com.factory.central.recipe.signal.LineSignalEngine;
import com.factory.central.stream.RecipeStreamEvent;
import com.factory.central.stream.RecipeStreamSink;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Component
public class AutoCommandCircuitBreaker implements CommandOutcomeListener {

    private final RecipeJdbcRepository recipeRepository;
    private final RecipeExecutionLogJdbcRepository executionLogRepository;
    private final RecipeProperties properties;
    private final RecipeStreamSink recipeStreamSink;
    private final LineSignalEngine lineSignalEngine;
    private final RecipeIdGenerator idGenerator;
    private final Clock clock;
    private final RecipeMetrics recipeMetrics;

    public AutoCommandCircuitBreaker(
            RecipeJdbcRepository recipeRepository,
            RecipeExecutionLogJdbcRepository executionLogRepository,
            RecipeProperties properties,
            @Lazy RecipeStreamSink recipeStreamSink,
            @Lazy LineSignalEngine lineSignalEngine,
            RecipeIdGenerator idGenerator,
            Clock clock,
            RecipeMetrics recipeMetrics) {
        this.recipeRepository = recipeRepository;
        this.executionLogRepository = executionLogRepository;
        this.properties = properties;
        this.recipeStreamSink = recipeStreamSink;
        this.lineSignalEngine = lineSignalEngine;
        this.idGenerator = idGenerator;
        this.clock = clock;
        this.recipeMetrics = recipeMetrics;
    }

    @Override
    @Transactional
    public void onCommandTerminalOutcome(CommandOutcomeEvent event) {
        if (event == null || event.recipeId() == null) {
            return;
        }
        Recipe recipe = recipeRepository.lockRecipeForUpdate(event.recipeId()).orElse(null);
        if (recipe == null || !recipe.live()) {
            return;
        }
        RecipeExecutionLog exec = executionLogRepository.findByCommandId(event.commandId()).orElse(null);
        if (exec == null
                || event.recipeVersionId() == null
                || !event.recipeVersionId().equals(recipe.liveVersionId())
                || exec.liveEpoch() != recipe.liveEpoch()) {
            return;
        }
        Instant now = clock.instant().truncatedTo(ChronoUnit.MICROS);
        if (event.status() == CommandStatus.ACKED) {
            recipeRepository.resetFailures(recipe.id());
            return;
        }
        if (!isFailure(event.status())) {
            return;
        }
        recipeRepository.incrementFailures(recipe.id());
        Recipe updated = recipeRepository.findRecipe(recipe.id()).orElse(recipe);
        if (updated.consecutiveAutoFailures() >= properties.getRule().getCircuitBreakerThreshold()) {
            recipeRepository.clearLive(recipe.id(), "CIRCUIT_TRIPPED", "system:recipe", now);
            executionLogRepository.insert(new RecipeExecutionLog(
                    idGenerator.newId(),
                    recipe.id(),
                    recipe.liveVersionId(),
                    recipe.liveEpoch(),
                    recipe.siteId(),
                    recipe.lineId(),
                    now,
                    Map.of(),
                    RecipeExecutionOutcome.CIRCUIT_TRIPPED,
                    event.commandId() == null ? null : event.commandId().toString(),
                    null));
            recipeMetrics.recordAutoCircuitTrip(recipe.siteId(), recipe.lineId());
            afterCommit(() -> {
                lineSignalEngine.reconcileLine(recipe.siteId(), recipe.lineId());
                recipeStreamSink.publishRecipeEvent(RecipeStreamEvent.circuitTripped(
                        recipe.siteId(), recipe.lineId(), recipe.id(), recipe.liveVersionId()));
            });
        }
    }

    private static boolean isFailure(CommandStatus status) {
        return status == CommandStatus.FAILED_EDGE || status == CommandStatus.TIMEOUT;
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
