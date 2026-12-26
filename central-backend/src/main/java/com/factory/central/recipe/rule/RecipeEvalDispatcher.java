package com.factory.central.recipe.rule;

import com.factory.central.recipe.service.RecipeLiveEvaluatorService;
import com.factory.central.recipe.signal.LineKey;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Component;

@Component
public class RecipeEvalDispatcher {

    private static final Logger log = LoggerFactory.getLogger(RecipeEvalDispatcher.class);

    private final Executor executor;
    private final RecipeLiveEvaluatorService evaluator;
    private final DwellEpochRegistry dwellEpochRegistry;
    private final ConcurrentHashMap<LineKey, Object> lineLocks = new ConcurrentHashMap<>();

    public RecipeEvalDispatcher(
            @org.springframework.beans.factory.annotation.Qualifier("recipeRuleEvalExecutor") Executor executor,
            @Lazy RecipeLiveEvaluatorService evaluator,
            DwellEpochRegistry dwellEpochRegistry) {
        this.executor = executor;
        this.evaluator = evaluator;
        this.dwellEpochRegistry = dwellEpochRegistry;
    }

    public void submit(RecipeEvalTask task) {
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
