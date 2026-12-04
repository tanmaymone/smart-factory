package com.factory.central.batchai.service;

import com.factory.central.batchai.BatchAiIdGenerator;
import com.factory.central.batchai.domain.PhaseSummaryStatus;
import com.factory.central.batchai.persistence.BatchPhaseSummaryJdbcRepository;
import com.factory.central.batchai.persistence.BatchPhaseSummaryRow;
import com.factory.central.recipe.BatchLifecycleSnapshot;
import com.factory.central.recipe.BatchProfileReadPort;
import java.time.Clock;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class BatchPhaseSummaryWriter {

    private final BatchProfileReadPort batchProfileReadPort;
    private final BatchPhaseSummaryJdbcRepository summaryRepository;
    private final BatchAiIdGenerator idGenerator;
    private final Clock clock;

    public BatchPhaseSummaryWriter(
            BatchProfileReadPort batchProfileReadPort,
            BatchPhaseSummaryJdbcRepository summaryRepository,
            BatchAiIdGenerator idGenerator,
            Clock clock) {
        this.batchProfileReadPort = batchProfileReadPort;
        this.summaryRepository = summaryRepository;
        this.idGenerator = idGenerator;
        this.clock = clock;
    }

    @Transactional
    public boolean persistIfConsistent(ComputedPhaseSummary computed, BatchLifecycleSnapshot expectedLifecycle) {
        summaryRepository.acquirePhaseLock(computed.batchRunId(), computed.phaseId());
        Optional<BatchLifecycleSnapshot> current =
                batchProfileReadPort.lockBatchRunForShareAndReadLifecycle(computed.batchRunId());
        if (current.isEmpty() || !lifecycleMatches(expectedLifecycle, current.get())) {
            return false;
        }
        UUID id = summaryRepository
                .findByBatchAndPhase(computed.batchRunId(), computed.phaseId())
                .map(BatchPhaseSummaryRow::id)
                .orElseGet(idGenerator::newId);
        Instant extractedAt = clock.instant();
        Instant finalizedAt = computed.status() == PhaseSummaryStatus.FINALIZED ? extractedAt : null;
        BatchPhaseSummaryRow row = new BatchPhaseSummaryRow(
                id,
                computed.batchRunId(),
                computed.recipeVersionId(),
                computed.phaseId(),
                computed.siteId(),
                computed.lineId(),
                computed.phaseCode(),
                computed.sequenceOrder(),
                computed.status(),
                computed.windowStart(),
                computed.windowEnd(),
                computed.durationSec(),
                computed.telemetryJson(),
                computed.commandJson(),
                computed.logbookJson(),
                computed.logbookReadingCount(),
                computed.logbookTruncated(),
                extractedAt,
                finalizedAt);
        summaryRepository.upsert(row);
        return true;
    }

    private static boolean lifecycleMatches(BatchLifecycleSnapshot expected, BatchLifecycleSnapshot current) {
        return Objects.equals(expected.status(), current.status())
                && Objects.equals(expected.currentPhaseId(), current.currentPhaseId())
                && expected.phaseHistoryCount() == current.phaseHistoryCount();
    }
}