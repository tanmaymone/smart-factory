package com.factory.central.batchai.scheduler;

import com.factory.central.batchai.service.BatchPhaseSummaryExtractor;
import com.factory.central.recipe.BatchProfileReadPort;
import com.factory.central.recipe.BatchRunProfileView;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "app.scheduling.enabled", havingValue = "true", matchIfMissing = true)
public class BatchPhaseSummaryIncrementalScheduler {

    private final BatchProfileReadPort batchProfileReadPort;
    private final BatchPhaseSummaryExtractor extractor;

    public BatchPhaseSummaryIncrementalScheduler(
            BatchProfileReadPort batchProfileReadPort, BatchPhaseSummaryExtractor extractor) {
        this.batchProfileReadPort = batchProfileReadPort;
        this.extractor = extractor;
    }

    @Scheduled(fixedDelayString = "${app.batchai.extraction.incremental-interval-ms:30000}")
    public void refreshRunningBatches() {
        for (BatchRunProfileView batch : batchProfileReadPort.findRunningBatches()) {
            extractor.extractBackground(batch.id());
        }
    }
}