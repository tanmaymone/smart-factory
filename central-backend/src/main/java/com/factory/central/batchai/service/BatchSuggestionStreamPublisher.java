package com.factory.central.batchai.service;

import com.factory.central.batchai.persistence.AiBatchSuggestionRow;
import com.factory.central.stream.BatchStreamEvent;
import com.factory.central.stream.BatchStreamSink;
import java.time.Instant;
import org.springframework.stereotype.Component;

@Component
public class BatchSuggestionStreamPublisher {

    private final BatchStreamSink batchStreamSink;

    public BatchSuggestionStreamPublisher(BatchStreamSink batchStreamSink) {
        this.batchStreamSink = batchStreamSink;
    }

    public void publishCreated(AiBatchSuggestionRow row, Instant capturedAt) {
        batchStreamSink.publishBatchEvent(BatchStreamEvent.suggestionCreated(
                row.siteId(),
                row.lineId(),
                row.batchRunId(),
                capturedAt,
                payload(row)));
    }

    public void publishUpdated(AiBatchSuggestionRow row, Instant capturedAt) {
        batchStreamSink.publishBatchEvent(BatchStreamEvent.suggestionUpdated(
                row.siteId(),
                row.lineId(),
                row.batchRunId(),
                capturedAt,
                payload(row)));
    }

    private static BatchStreamEvent.SuggestionPayload payload(AiBatchSuggestionRow row) {
        return new BatchStreamEvent.SuggestionPayload(
                row.id(),
                row.phaseId(),
                row.triggerType().name(),
                row.guardrailStatus().name(),
                row.status().name(),
                row.expiresAt(),
                row.commandId(),
                row.reviewedBy(),
                row.dismissalReason() == null ? null : row.dismissalReason().name());
    }
}