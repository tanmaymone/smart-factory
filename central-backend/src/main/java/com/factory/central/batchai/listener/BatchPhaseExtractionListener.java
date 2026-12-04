package com.factory.central.batchai.listener;

import com.factory.central.batchai.service.BatchPhaseSummaryExtractor;
import com.factory.central.recipe.BatchPhaseLifecycleEvent;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
@ConditionalOnProperty(prefix = "app.batchai.extraction", name = "lifecycle-listener-enabled", matchIfMissing = true)
public class BatchPhaseExtractionListener {

    private final BatchPhaseSummaryExtractor extractor;
    private final ThreadPoolTaskExecutor executor;

    public BatchPhaseExtractionListener(
            BatchPhaseSummaryExtractor extractor,
            @Qualifier("batchAiExtractionExecutor") ThreadPoolTaskExecutor executor) {
        this.extractor = extractor;
        this.executor = executor;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onPhaseLifecycle(BatchPhaseLifecycleEvent event) {
        executor.execute(() -> extractor.extractBackground(event.batchRunId()));
    }
}