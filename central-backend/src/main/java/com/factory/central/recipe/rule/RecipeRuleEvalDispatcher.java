package com.factory.central.recipe.rule;

import com.factory.central.recipe.RecipeProperties;
import com.factory.central.recipe.service.RecipeRuleEvaluatorService;
import com.factory.central.recipe.signal.LineKey;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

@Component
public class RecipeRuleEvalDispatcher {

    private static final Logger log = LoggerFactory.getLogger(RecipeRuleEvalDispatcher.class);

    private final Executor executor;
    private final RecipeRuleEvaluatorService evaluator;
    private final DwellEpochRegistry dwellEpochRegistry;
    private final ConcurrentHashMap<LineKey, Object> lineLocks = new ConcurrentHashMap<>();

    public RecipeRuleEvalDispatcher(
            @org.springframework.beans.factory.annotation.Qualifier("recipeRuleEvalExecutor") Executor executor,
            RecipeRuleEvaluatorService evaluator,
            DwellEpochRegistry dwellEpochRegistry,
            RecipeProperties properties) {
        this.executor = executor;
        this.evaluator = evaluator;
        this.dwellEpochRegistry = dwellEpochRegistry;
    }

    public void submit(RuleEvalTask task) {
        Object lock = lineLocks.computeIfAbsent(task.lineKey(), k -> new Object());
        try {
            executor.execute(new RuleEvalRunnable(task.lineKey(), () -> {
                synchronized (lock) {
                    evaluator.evaluateTask(task);
                }
            }));
        } catch (RejectedExecutionException ex) {
            dwellEpochRegistry.resetLineDwell(task.lineKey());
            log.warn("recipe-rule-eval submit rejected for {}", task.lineKey());
        }
    }
}