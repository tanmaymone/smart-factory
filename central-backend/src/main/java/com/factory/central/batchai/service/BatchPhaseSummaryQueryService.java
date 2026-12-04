package com.factory.central.batchai.service;

import com.factory.central.batchai.domain.BatchAiErrorCode;
import com.factory.central.batchai.domain.BatchAiException;
import com.factory.central.batchai.persistence.BatchPhaseSummaryJdbcRepository;
import com.factory.central.batchai.persistence.BatchPhaseSummaryRow;
import com.factory.central.batchai.web.dto.BatchPhaseSummaryDtos.BatchPhaseSummaryResponse;
import com.factory.central.recipe.BatchProfileReadPort;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class BatchPhaseSummaryQueryService {

    private final BatchProfileReadPort batchProfileReadPort;
    private final BatchPhaseSummaryJdbcRepository summaryRepository;
    private final BatchPhaseSummaryJsonMapper jsonMapper;

    public BatchPhaseSummaryQueryService(
            BatchProfileReadPort batchProfileReadPort,
            BatchPhaseSummaryJdbcRepository summaryRepository,
            BatchPhaseSummaryJsonMapper jsonMapper) {
        this.batchProfileReadPort = batchProfileReadPort;
        this.summaryRepository = summaryRepository;
        this.jsonMapper = jsonMapper;
    }

    @Transactional(readOnly = true)
    public List<BatchPhaseSummaryResponse> list(UUID batchId, UUID phaseId) {
        requireBatch(batchId);
        if (phaseId != null && !phaseBelongsToBatch(batchId, phaseId)) {
            throw new BatchAiException(
                    BatchAiErrorCode.PHASE_NOT_FOUND, "Phase not found for batch", HttpStatus.NOT_FOUND);
        }
        return summaryRepository.listByBatch(batchId, phaseId).stream().map(this::toResponse).toList();
    }

    private void requireBatch(UUID batchId) {
        batchProfileReadPort.findBatchRun(batchId).orElseThrow(() -> new BatchAiException(
                BatchAiErrorCode.BATCH_NOT_FOUND, "Batch not found", HttpStatus.NOT_FOUND));
    }

    private boolean phaseBelongsToBatch(UUID batchId, UUID phaseId) {
        return batchProfileReadPort.findBatchRun(batchId).stream()
                .flatMap(batch -> batchProfileReadPort.listPhases(batch.recipeVersionId()).stream())
                .anyMatch(phase -> phase.id().equals(phaseId));
    }

    BatchPhaseSummaryResponse toResponse(BatchPhaseSummaryRow row) {
        return new BatchPhaseSummaryResponse(
                row.id(),
                row.batchRunId(),
                row.recipeVersionId(),
                row.phaseId(),
                row.siteId(),
                row.lineId(),
                row.phaseCode(),
                row.sequenceOrder(),
                row.extractionStatus(),
                row.windowStart(),
                row.windowEnd(),
                row.durationSec(),
                jsonMapper.readTelemetry(row.telemetryStatsJson()),
                jsonMapper.readCommands(row.commandStatsJson()),
                jsonMapper.readLogbook(row.logbookSnapshotJson()),
                row.logbookReadingCount(),
                row.logbookTruncated(),
                row.extractedAt(),
                row.finalizedAt());
    }
}