package com.factory.central.batchai.scheduler;

import com.factory.central.batchai.BatchAiMetrics;
import com.factory.central.batchai.persistence.AiBatchSuggestionJdbcRepository;
import com.factory.central.batchai.persistence.AiBatchSuggestionRow;
import com.factory.central.batchai.service.BatchSuggestionStreamPublisher;
import com.factory.central.batchai.BatchAiProperties;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "app.scheduling.enabled", havingValue = "true", matchIfMissing = true)
public class BatchSuggestionExpirySweeper {

    private final AiBatchSuggestionJdbcRepository repository;
    private final BatchSuggestionStreamPublisher streamPublisher;
    private final BatchAiProperties properties;
    private final Clock clock;
    private final BatchAiMetrics batchAiMetrics;

    public BatchSuggestionExpirySweeper(
            AiBatchSuggestionJdbcRepository repository,
            BatchSuggestionStreamPublisher streamPublisher,
            BatchAiProperties properties,
            Clock clock,
            BatchAiMetrics batchAiMetrics) {
        this.repository = repository;
        this.streamPublisher = streamPublisher;
        this.properties = properties;
        this.clock = clock;
        this.batchAiMetrics = batchAiMetrics;
    }

    @Scheduled(fixedDelayString = "${app.batchai.suggestions.expiry-sweep-ms:5000}")
    public void sweep() {
        sweepExpired(clock.instant());
    }

    public void sweepExpired(Instant now) {
        List<AiBatchSuggestionRow> expired =
                repository.listExpiredPending(now, properties.getSuggestions().getExpirySweepBatchSize());
        for (AiBatchSuggestionRow row : expired) {
            if (repository.expirePending(row.id(), now) == 1) {
                batchAiMetrics.recordDisposition(row.siteId(), row.lineId(), "EXPIRED", "NONE");
                repository.findById(row.id()).ifPresent(updated -> streamPublisher.publishUpdated(updated, now));
            }
        }
    }
}