package com.factory.central.batchai.service;

import com.factory.central.batchai.BatchAiProperties;
import com.factory.central.batchai.domain.BatchAiErrorCode;
import com.factory.central.batchai.domain.BatchAiException;
import com.factory.central.batchai.domain.PhaseSummaryStatus;
import com.factory.central.batchai.web.dto.BatchPhaseSummaryDtos.LogbookReadingSnapshotDto;
import com.factory.central.batchai.web.dto.BatchPhaseSummaryDtos.PhaseCommandStatsDto;
import com.factory.central.batchai.web.dto.BatchPhaseSummaryDtos.TagPhaseTelemetryStatsDto;
import com.factory.central.command.read.BatchCommandInterventionPort;
import com.factory.central.command.read.BatchCommandInterventionPort.CommandInterventionRow;
import com.factory.central.ingestion.read.TelemetryWindowReadPort;
import com.factory.central.ingestion.read.TelemetryWindowReadPort.TelemetryRowLimitExceededException;
import com.factory.central.ingestion.read.TelemetryWindowReadPort.TelemetrySampleRow;
import com.factory.central.logbook.LogbookReadingWindowPort;
import com.factory.central.logbook.LogbookReadingWindowPort.LogbookReadingSnapshotRow;
import com.factory.central.recipe.BatchExtractionSnapshot;
import com.factory.central.recipe.BatchLifecycleSnapshot;
import com.factory.central.recipe.BatchProfileReadPort;
import com.factory.central.recipe.BatchRunProfileView;
import com.factory.central.recipe.PhaseIntervalView;
import com.factory.central.recipe.PhaseSignalAggregateView;
import com.factory.central.recipe.RecipePhaseProfileView;
import com.factory.central.recipe.TargetSetpointView;
import com.factory.central.registry.RegistryScopeLookup;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

@Service
public class BatchPhaseSummaryExtractor {

    private static final Logger log = LoggerFactory.getLogger(BatchPhaseSummaryExtractor.class);

    private final BatchProfileReadPort batchProfileReadPort;
    private final TelemetryWindowReadPort telemetryWindowReadPort;
    private final BatchCommandInterventionPort commandInterventionPort;
    private final LogbookReadingWindowPort logbookReadingWindowPort;
    private final RegistryScopeLookup registryScopeLookup;
    private final BatchAiProperties properties;
    private final BatchPhaseSummaryJsonMapper jsonMapper;
    private final BatchPhaseSummaryWriter writer;
    private final BatchPhaseSummaryQueryService queryService;

    public BatchPhaseSummaryExtractor(
            BatchProfileReadPort batchProfileReadPort,
            TelemetryWindowReadPort telemetryWindowReadPort,
            BatchCommandInterventionPort commandInterventionPort,
            LogbookReadingWindowPort logbookReadingWindowPort,
            RegistryScopeLookup registryScopeLookup,
            BatchAiProperties properties,
            BatchPhaseSummaryJsonMapper jsonMapper,
            BatchPhaseSummaryWriter writer,
            BatchPhaseSummaryQueryService queryService) {
        this.batchProfileReadPort = batchProfileReadPort;
        this.telemetryWindowReadPort = telemetryWindowReadPort;
        this.commandInterventionPort = commandInterventionPort;
        this.logbookReadingWindowPort = logbookReadingWindowPort;
        this.registryScopeLookup = registryScopeLookup;
        this.properties = properties;
        this.jsonMapper = jsonMapper;
        this.writer = writer;
        this.queryService = queryService;
    }

    public List<com.factory.central.batchai.web.dto.BatchPhaseSummaryDtos.BatchPhaseSummaryResponse> extractManual(
            UUID batchId, UUID phaseId) {
        runExtraction(batchId, phaseId, true);
        return queryService.list(batchId, phaseId);
    }

    public void extractBackground(UUID batchId) {
        try {
            runExtraction(batchId, null, false);
        } catch (BatchAiException ex) {
            if (BatchAiErrorCode.EXTRACTION_ROW_LIMIT_EXCEEDED.equals(ex.getCode())) {
                log.warn("batch-ai extraction aborted for {}: {}", batchId, ex.getMessage());
                return;
            }
            throw ex;
        }
    }

    private void runExtraction(UUID batchId, UUID phaseIdFilter, boolean manual) {
        BatchExtractionSnapshot snapshot = batchProfileReadPort
                .readExtractionSnapshot(batchId)
                .orElseThrow(() -> new BatchAiException(
                        BatchAiErrorCode.BATCH_NOT_FOUND, "Batch not found", HttpStatus.NOT_FOUND));
        BatchRunProfileView batch = snapshot.batchRun();
        if (manual && "PLANNED".equals(batch.status()) && snapshot.lifecycle().phaseHistoryCount() == 0) {
            throw new BatchAiException(
                    BatchAiErrorCode.BATCH_NOT_STARTED, "Batch has not started", HttpStatus.UNPROCESSABLE_ENTITY);
        }
        if (phaseIdFilter != null && snapshot.intervals().stream().noneMatch(i -> i.phaseId().equals(phaseIdFilter))) {
            boolean known = batchProfileReadPort.listPhases(batch.recipeVersionId()).stream()
                    .anyMatch(p -> p.id().equals(phaseIdFilter));
            if (!known) {
                throw new BatchAiException(
                        BatchAiErrorCode.PHASE_NOT_FOUND, "Phase not found for batch", HttpStatus.NOT_FOUND);
            }
        }
        Map<UUID, List<PhaseIntervalView>> grouped = groupIntervals(snapshot.intervals());
        Set<String> tagCodes =
                batchProfileReadPort.resolveTrackedTags(batch.siteId(), batch.lineId(), batch.recipeVersionId());
        Map<String, TargetSetpointView> setpoints = setpointsByTag(batch.recipeVersionId());
        Map<String, String> units = unitsByTag(batch.siteId(), batch.lineId(), tagCodes);
        BatchLifecycleSnapshot expectedLifecycle = snapshot.lifecycle();
        for (var entry : grouped.entrySet()) {
            UUID phaseId = entry.getKey();
            if (phaseIdFilter != null && !phaseIdFilter.equals(phaseId)) {
                continue;
            }
            List<PhaseIntervalView> intervals = entry.getValue();
            PhaseWork work = toPhaseWork(intervals);
            ComputedPhaseSummary computed;
            try {
                computed = computePhase(batch, work, tagCodes, setpoints, units);
            } catch (TelemetryRowLimitExceededException ex) {
                if (manual) {
                    throw new BatchAiException(
                            BatchAiErrorCode.EXTRACTION_ROW_LIMIT_EXCEEDED,
                            ex.getMessage(),
                            HttpStatus.SERVICE_UNAVAILABLE);
                }
                throw ex;
            }
            boolean persisted = writer.persistIfConsistent(computed, expectedLifecycle);
            if (!persisted && manual) {
                BatchExtractionSnapshot retry = batchProfileReadPort
                        .readExtractionSnapshot(batchId)
                        .orElseThrow();
                List<PhaseIntervalView> retryIntervals =
                        groupIntervals(retry.intervals()).getOrDefault(phaseId, List.of());
                PhaseWork retryWork = retryIntervals.isEmpty() ? work : toPhaseWork(retryIntervals);
                computed = computePhase(retry.batchRun(), retryWork, tagCodes, setpoints, units);
                writer.persistIfConsistent(computed, retry.lifecycle());
            } else if (!persisted) {
                log.debug("skipped stale batch-ai write for batch={} phase={}", batchId, phaseId);
            }
        }
    }

    private ComputedPhaseSummary computePhase(
            BatchRunProfileView batch,
            PhaseWork work,
            Set<String> tagCodes,
            Map<String, TargetSetpointView> setpoints,
            Map<String, String> units) {
        batchProfileReadPort.flushSignalMetrics();
        Map<String, BatchPhaseTelemetryStatsBuilder.TagAccumulator> telemetry =
                BatchPhaseTelemetryStatsBuilder.newAccumulators(tagCodes);
        Map<String, SampleTail> tails = new HashMap<>();
        for (PhaseIntervalView interval : work.intervals()) {
            streamTelemetry(batch, interval, tagCodes, telemetry, tails, setpoints);
            Instant end = intervalEnd(interval);
            for (BatchPhaseTelemetryStatsBuilder.TagAccumulator acc : telemetry.values()) {
                TargetSetpointView sp = setpoints.get(acc.tagCode());
                double deadband = deadbandFor(batch.siteId(), batch.lineId(), acc.tagCode());
                SampleTail tail = tails.get(acc.tagCode());
                if (tail != null) {
                    acc.holdSegment(tail.time(), end, tail.value(), sp, deadband);
                }
                acc.closeInterval(end, sp, deadband);
            }
        }
        List<CommandInterventionRow> allCommands = new ArrayList<>();
        List<LogbookReadingSnapshotRow> allLogbook = new ArrayList<>();
        boolean truncated = false;
        int logbookCap = properties.getExtraction().getMaxLogbookReadingsPerPhase();
        for (PhaseIntervalView interval : work.intervals()) {
            allCommands.addAll(commandInterventionPort.findInWindow(
                    batch.siteId(), batch.lineId(), batch.id(), interval.windowStart(), intervalEnd(interval)));
            List<LogbookReadingSnapshotRow> chunk = logbookReadingWindowPort.findInWindow(
                    batch.siteId(), batch.lineId(), interval.windowStart(), intervalEnd(interval), logbookCap);
            if (allLogbook.size() + chunk.size() > logbookCap) {
                truncated = true;
                int remaining = Math.max(0, logbookCap - allLogbook.size());
                allLogbook.addAll(chunk.subList(0, Math.min(remaining, chunk.size())));
            } else {
                allLogbook.addAll(chunk);
                if (chunk.size() >= logbookCap) {
                    truncated = true;
                }
            }
        }
        Map<String, PhaseSignalAggregateView> signals =
                batchProfileReadPort.aggregateSignalMetrics(batch.id(), work.intervals(), tagCodes);
        Map<String, TagPhaseTelemetryStatsDto> telemetryDto = BatchPhaseTelemetryStatsBuilder.finalizeStats(
                telemetry, signals, setpoints, units, work.durationSec());
        PhaseCommandStatsDto commandDto = BatchPhaseCommandStatsBuilder.aggregate(allCommands);
        List<LogbookReadingSnapshotDto> logbookDto = allLogbook.stream().map(this::toLogbookDto).toList();
        return new ComputedPhaseSummary(
                batch.id(),
                batch.recipeVersionId(),
                work.phaseId(),
                batch.siteId(),
                batch.lineId(),
                work.phaseCode(),
                work.sequenceOrder(),
                work.status(),
                work.windowStart(),
                work.windowEnd(),
                work.durationSec(),
                jsonMapper.writeTelemetry(telemetryDto),
                jsonMapper.writeCommands(commandDto),
                jsonMapper.writeLogbook(logbookDto),
                logbookDto.size(),
                truncated);
    }

    private void streamTelemetry(
            BatchRunProfileView batch,
            PhaseIntervalView interval,
            Set<String> tagCodes,
            Map<String, BatchPhaseTelemetryStatsBuilder.TagAccumulator> telemetry,
            Map<String, SampleTail> tails,
            Map<String, TargetSetpointView> setpoints) {
        var props = properties.getExtraction();
        telemetryWindowReadPort.streamGoodNumericSamples(
                batch.siteId(),
                batch.lineId(),
                tagCodes,
                interval.windowStart(),
                interval.windowEnd(),
                interval.endInclusive(),
                props.getQueryTimeoutMs(),
                props.getMaxTelemetryRowsPerQuery(),
                row -> applySample(batch.siteId(), batch.lineId(), row, telemetry, tails, setpoints));
    }

    private void applySample(
            String siteId,
            String lineId,
            TelemetrySampleRow row,
            Map<String, BatchPhaseTelemetryStatsBuilder.TagAccumulator> telemetry,
            Map<String, SampleTail> tails,
            Map<String, TargetSetpointView> setpoints) {
        TargetSetpointView sp = setpoints.get(row.tagCode());
        double deadband = deadbandFor(siteId, lineId, row.tagCode());
        BatchPhaseTelemetryStatsBuilder.TagAccumulator acc = telemetry.get(row.tagCode());
        if (acc == null) {
            return;
        }
        SampleTail tail = tails.get(row.tagCode());
        if (tail != null) {
            acc.holdSegment(tail.time(), row.time(), tail.value(), sp, deadband);
        }
        BatchPhaseTelemetryStatsBuilder.ingestSample(telemetry, row);
        tails.put(row.tagCode(), new SampleTail(row.time(), row.numericValue()));
    }

    private double deadbandFor(String siteId, String lineId, String tagCode) {
        return registryScopeLookup
                .findLineTagByCode(siteId, lineId, tagCode)
                .map(t -> t.deadband())
                .orElse(0.0);
    }

    private static Instant intervalEnd(PhaseIntervalView interval) {
        return interval.windowEnd();
    }

    private Map<String, TargetSetpointView> setpointsByTag(UUID recipeVersionId) {
        Map<String, TargetSetpointView> map = new HashMap<>();
        for (RecipePhaseProfileView phase : batchProfileReadPort.listPhases(recipeVersionId)) {
            for (TargetSetpointView sp : phase.targetSetpoints()) {
                map.putIfAbsent(sp.tagCode(), sp);
            }
        }
        return map;
    }

    private Map<String, String> unitsByTag(String siteId, String lineId, Set<String> tagCodes) {
        Map<String, String> units = new HashMap<>();
        for (String code : tagCodes) {
            registryScopeLookup
                    .findLineTagByCode(siteId, lineId, code)
                    .ifPresent(t -> units.put(code, t.unit()));
        }
        return units;
    }

    private static Map<UUID, List<PhaseIntervalView>> groupIntervals(List<PhaseIntervalView> intervals) {
        return intervals.stream()
                .collect(Collectors.groupingBy(PhaseIntervalView::phaseId, LinkedHashMap::new, Collectors.toList()));
    }

    private static PhaseWork toPhaseWork(List<PhaseIntervalView> intervals) {
        intervals = intervals.stream()
                .sorted(Comparator.comparing(PhaseIntervalView::windowStart))
                .toList();
        PhaseIntervalView first = intervals.getFirst();
        Instant start = intervals.stream().map(PhaseIntervalView::windowStart).min(Instant::compareTo).orElse(first.windowStart());
        Instant end = intervals.stream().map(PhaseIntervalView::windowEnd).max(Instant::compareTo).orElse(first.windowEnd());
        double duration = intervals.stream().mapToDouble(i -> durationOf(i)).sum();
        boolean finalized = intervals.stream().allMatch(PhaseIntervalView::finalized);
        PhaseSummaryStatus status = finalized ? PhaseSummaryStatus.FINALIZED : PhaseSummaryStatus.IN_PROGRESS;
        return new PhaseWork(first.phaseId(), first.phaseCode(), first.sequenceOrder(), intervals, status, start, end, duration);
    }

    private static double durationOf(PhaseIntervalView interval) {
        long ms = Math.max(0, Duration.between(interval.windowStart(), interval.windowEnd()).toMillis());
        return ms / 1000.0;
    }

    private LogbookReadingSnapshotDto toLogbookDto(LogbookReadingSnapshotRow row) {
        Boolean outOfRange = null;
        if (row.valueNumeric() != null && row.minValue() != null && row.valueNumeric() < row.minValue()) {
            outOfRange = true;
        } else if (row.valueNumeric() != null && row.maxValue() != null && row.valueNumeric() > row.maxValue()) {
            outOfRange = true;
        } else if (row.valueNumeric() != null && row.minValue() != null && row.maxValue() != null) {
            outOfRange = false;
        }
        return new LogbookReadingSnapshotDto(
                row.readingId(),
                row.equipmentId(),
                row.equipmentBusinessId(),
                row.parameterId(),
                row.parameterName(),
                row.unit(),
                row.linkedTagCode(),
                row.valueText(),
                row.valueNumeric(),
                row.minValue(),
                row.maxValue(),
                outOfRange,
                row.recordedAt());
    }

    private record SampleTail(Instant time, double value) {}

    private record PhaseWork(
            UUID phaseId,
            String phaseCode,
            int sequenceOrder,
            List<PhaseIntervalView> intervals,
            PhaseSummaryStatus status,
            Instant windowStart,
            Instant windowEnd,
            double durationSec) {}
}