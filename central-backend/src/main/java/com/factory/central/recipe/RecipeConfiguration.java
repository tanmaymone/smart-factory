package com.factory.central.recipe;

import com.factory.central.recipe.rule.DwellEpochRegistry;
import com.factory.central.recipe.rule.RuleEvalRunnable;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionHandler;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableConfigurationProperties(RecipeProperties.class)
public class RecipeConfiguration {

    private static final Logger log = LoggerFactory.getLogger(RecipeConfiguration.class);

    @Bean(destroyMethod = "shutdown")
    @Qualifier("recipeRuleEvalExecutor")
    ExecutorService recipeRuleEvalExecutor(RecipeProperties properties, DwellEpochRegistry dwellEpochRegistry) {
        int pool = properties.getRule().getEvalPoolSize();
        int queue = properties.getRule().getEvalQueueCapacity();
        RejectedExecutionHandler handler = (r, executor) -> {
            if (r instanceof RuleEvalRunnable eval) {
                dwellEpochRegistry.resetLineDwell(eval.lineKey());
            }
            log.warn("recipe-rule-eval queue saturated; resetting line dwell (fail-closed)");
        };
        return new ThreadPoolExecutor(
                pool,
                pool,
                0L,
                TimeUnit.MILLISECONDS,
                new ArrayBlockingQueue<>(queue),
                daemonFactory("recipe-rule-eval"),
                handler);
    }

    @Bean(destroyMethod = "shutdown")
    @Qualifier("recipeCircuitTripExecutor")
    ExecutorService recipeCircuitTripExecutor() {
        return new ThreadPoolExecutor(
                1,
                1,
                0L,
                TimeUnit.MILLISECONDS,
                new ArrayBlockingQueue<>(256),
                daemonFactory("recipe-circuit-trip"),
                new ThreadPoolExecutor.DiscardOldestPolicy());
    }

    private static ThreadFactory daemonFactory(String name) {
        return r -> {
            Thread t = new Thread(r, name);
            t.setDaemon(true);
            return t;
        };
    }
}
