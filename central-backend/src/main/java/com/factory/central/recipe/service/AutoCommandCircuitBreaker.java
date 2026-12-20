package com.factory.central.recipe.service;

import com.factory.central.command.CommandOutcomeEvent;
import com.factory.central.command.CommandOutcomeListener;
import com.factory.central.command.CommandStatus;
import com.factory.central.recipe.domain.Recipe;
import com.factory.central.recipe.domain.RecipeExecutionLog;
import com.factory.central.recipe.persistence.RecipeExecutionLogJdbcRepository;
import com.factory.central.recipe.persistence.RecipeJdbcRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class AutoCommandCircuitBreaker implements CommandOutcomeListener {

    private final RecipeJdbcRepository recipeRepository;
    private final RecipeExecutionLogJdbcRepository executionLogRepository;
    private final RecipeInterventionCoordinator interventionCoordinator;

    public AutoCommandCircuitBreaker(
            RecipeJdbcRepository recipeRepository,
            RecipeExecutionLogJdbcRepository executionLogRepository,
            RecipeInterventionCoordinator interventionCoordinator) {
        this.recipeRepository = recipeRepository;
        this.executionLogRepository = executionLogRepository;
        this.interventionCoordinator = interventionCoordinator;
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
        if (event.status() == CommandStatus.ACKED) {
            recipeRepository.resetFailures(recipe.id());
            return;
        }
        if (!isFailure(event.status())) {
            return;
        }
        String detail = exec.detail();
        interventionCoordinator.recordAutoFailureAndMaybeNotify(
                recipe,
                event.recipeVersionId(),
                recipe.liveEpoch(),
                event.commandId(),
                detail == null || detail.isBlank() ? event.status().name() : detail);
    }

    private static boolean isFailure(CommandStatus status) {
        return status == CommandStatus.FAILED_EDGE || status == CommandStatus.TIMEOUT;
    }

}
