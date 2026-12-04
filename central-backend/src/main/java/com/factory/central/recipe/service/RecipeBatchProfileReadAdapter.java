package com.factory.central.recipe.service;

import com.factory.central.recipe.BatchExtractionSnapshot;
import com.factory.central.recipe.BatchLifecycleSnapshot;
import com.factory.central.recipe.BatchLiveSignalStatus;
import com.factory.central.recipe.BatchLiveSignalView;
import com.factory.central.recipe.BatchProfileReadPort;
import com.factory.central.recipe.BatchRunProfileView;
import com.factory.central.recipe.PhaseIntervalView;
import com.factory.central.recipe.PhaseSignalAggregateView;
import com.factory.central.recipe.RecipePhaseProfileView;
import com.factory.central.recipe.RecipeVersionProfileView;
import com.factory.central.recipe.TargetSetpointView;
import com.factory.central.recipe.domain.BatchRun;
import com.factory.central.recipe.domain.RecipePhase;
import com.factory.central.recipe.domain.RecipeVersion;
import com.factory.central.recipe.domain.TargetSetpoint;
import com.factory.central.recipe.persistence.BatchRunJdbcRepository;
import com.factory.central.recipe.persistence.RecipeJdbcRepository;
import com.factory.central.recipe.signal.BatchSignalEngine;
import com.factory.central.recipe.signal.BatchSignalMetricWriter;
import com.factory.central.recipe.signal.BatchSignalMetricsJdbcRepository;
import com.factory.central.recipe.signal.RecipeTrackedTagResolver;
import com.factory.central.recipe.web.dto.BatchSignalDtos.BatchLiveSignalsResponse;
import com.factory.central.recipe.web.dto.BatchSignalDtos.TagLiveSignalDto;
import java.time.Clock;
import java.time.Instant;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class RecipeBatchProfileReadAdapter implements BatchProfileReadPort {

    private final BatchRunJdbcRepository batchRepository;
    private final RecipeJdbcRepository recipeRepository;
    private final RecipeTrackedTagResolver tagResolver;
    private final BatchSignalMetricWriter metricWriter;
    private final BatchSignalMetricsJdbcRepository signalMetricsRepository;
    private final BatchSignalEngine batchSignalEngine;
    private final Clock clock;

    public RecipeBatchProfileReadAdapter(
            BatchRunJdbcRepository batchRepository,
            RecipeJdbcRepository recipeRepository,
            RecipeTrackedTagResolver tagResolver,
            BatchSignalMetricWriter metricWriter,
            BatchSignalMetricsJdbcRepository signalMetricsRepository,
            BatchSignalEngine batchSignalEngine,
            Clock clock) {
        this.batchRepository = batchRepository;
        this.recipeRepository = recipeRepository;
        this.tagResolver = tagResolver;
        this.metricWriter = metricWriter;
        this.signalMetricsRepository = signalMetricsRepository;
        this.batchSignalEngine = batchSignalEngine;
        this.clock = clock;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<BatchRunProfileView> findBatchRun(UUID batchId) {
        return batchRepository.findById(batchId).map(RecipeBatchProfileReadAdapter::toProfileView);
    }

    @Override
    @Transactional(readOnly = true)
    public Map<UUID, BatchRunProfileView> findBatchRunsByIds(Collection<UUID> batchIds) {
        Map<UUID, BatchRunProfileView> out = new HashMap<>();
        if (batchIds == null) {
            return out;
        }
        for (UUID id : batchIds) {
            batchRepository.findById(id).ifPresent(b -> out.put(id, toProfileView(b)));
        }
        return Map.copyOf(out);
    }

    @Override
    @Transactional(readOnly = true)
    public List<BatchRunProfileView> findRunningBatches() {
        return batchRepository.findAllRunning().stream().map(RecipeBatchProfileReadAdapter::toProfileView).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<RecipeVersionProfileView> findRecipeVersion(UUID recipeVersionId) {
        return recipeRepository.findVersion(recipeVersionId).map(RecipeBatchProfileReadAdapter::toVersionView);
    }

    @Override
    @Transactional
    public Optional<RecipeVersionProfileView> lockRecipeVersionForUpdate(UUID recipeVersionId) {
        return recipeRepository.lockVersionForUpdate(recipeVersionId).map(RecipeBatchProfileReadAdapter::toVersionView);
    }

    @Override
    @Transactional
    public Optional<BatchLifecycleSnapshot> lockBatchRunForShareAndReadLifecycle(UUID batchId) {
        return batchRepository
                .findShareState(batchId)
                .map(s -> new BatchLifecycleSnapshot(s.status(), s.currentPhaseId(), batchRepository.countPhaseHistory(batchId)));
    }

    @Override
    @Transactional(readOnly = true)
    public List<RecipePhaseProfileView> listPhases(UUID recipeVersionId) {
        return recipeRepository.listPhases(recipeVersionId).stream()
                .map(RecipeBatchProfileReadAdapter::toPhaseView)
                .toList();
    }

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Optional<BatchExtractionSnapshot> readExtractionSnapshot(UUID batchId) {
        Optional<BatchRun> batchOpt = batchRepository.findById(batchId);
        if (batchOpt.isEmpty()) {
            return Optional.empty();
        }
        BatchRun batch = batchOpt.get();
        var history = batchRepository.listPhaseHistory(batchId);
        long count = history.size();
        Instant asOf = BatchPhaseIntervalComputer.effectiveAsOf(clock.instant(), history);
        Map<UUID, RecipePhaseProfileView> phaseById = recipeRepository.listPhases(batch.recipeVersionId()).stream()
                .map(RecipeBatchProfileReadAdapter::toPhaseView)
                .collect(Collectors.toMap(RecipePhaseProfileView::id, p -> p, (a, b) -> a));
        List<PhaseIntervalView> intervals =
                BatchPhaseIntervalComputer.compute(batch, history, phaseById, asOf);
        BatchLifecycleSnapshot lifecycle = new BatchLifecycleSnapshot(batch.status().name(), batch.currentPhaseId(), count);
        return Optional.of(new BatchExtractionSnapshot(toProfileView(batch), lifecycle, asOf, intervals));
    }

    @Override
    @Transactional(readOnly = true)
    public Map<UUID, Set<UUID>> findVisitedPhaseIdsByBatchIds(Collection<UUID> batchIds) {
        Map<UUID, Set<UUID>> raw = batchRepository.findVisitedPhaseIdsByBatchIds(batchIds);
        Map<UUID, Set<UUID>> out = new HashMap<>();
        raw.forEach((k, v) -> out.put(k, Set.copyOf(v)));
        return out;
    }

    @Override
    @Transactional(readOnly = true)
    public Set<String> resolveTrackedTags(String siteId, String lineId, UUID recipeVersionId) {
        List<RecipePhase> phases = recipeRepository.listPhases(recipeVersionId);
        return tagResolver.resolve(siteId, lineId, phases).stream()
                .map(RecipeTrackedTagResolver.TrackedTag::tagCode)
                .collect(Collectors.toCollection(HashSet::new));
    }

    @Override
    public void flushSignalMetrics() {
        metricWriter.flushNow();
    }

    @Override
    @Transactional(readOnly = true)
    public Map<String, PhaseSignalAggregateView> aggregateSignalMetrics(
            UUID batchId, List<PhaseIntervalView> intervals, Collection<String> tagCodes) {
        if (intervals == null || intervals.isEmpty() || tagCodes == null || tagCodes.isEmpty()) {
            return Map.of();
        }
        PhaseIntervalView merged = mergeIntervals(intervals);
        var rows = signalMetricsRepository.aggregateForIntervals(
                batchId, merged.windowStart(), merged.windowEnd(), merged.endInclusive(), tagCodes);
        Map<String, PhaseSignalAggregateView> out = new HashMap<>();
        for (var row : rows) {
            out.put(
                    row.tagCode(),
                    new PhaseSignalAggregateView(
                            row.tagCode(),
                            row.peakAbsD1(),
                            row.peakAbsD2(),
                            row.meanD1(),
                            row.meanD2(),
                            row.validDerivativeCount(),
                            row.meanR2()));
        }
        return out;
    }

    @Override
    @Transactional(readOnly = true)
    public Map<String, BatchLiveSignalView> readLiveSignals(UUID batchId) {
        BatchLiveSignalsResponse live = batchSignalEngine.getLiveSignals(batchId, null);
        Map<String, BatchLiveSignalView> out = new HashMap<>();
        for (TagLiveSignalDto dto : live.signals()) {
            out.put(dto.tagCode(), toLiveView(dto));
        }
        return out;
    }

    private static PhaseIntervalView mergeIntervals(List<PhaseIntervalView> intervals) {
        PhaseIntervalView first = intervals.getFirst();
        Instant start = intervals.stream().map(PhaseIntervalView::windowStart).min(Instant::compareTo).orElse(first.windowStart());
        Instant end = intervals.stream().map(PhaseIntervalView::windowEnd).max(Instant::compareTo).orElse(first.windowEnd());
        boolean inclusive = intervals.stream().anyMatch(PhaseIntervalView::endInclusive);
        return new PhaseIntervalView(
                first.phaseId(), first.phaseCode(), first.sequenceOrder(), start, end, inclusive, first.finalized());
    }

    private static BatchLiveSignalView toLiveView(TagLiveSignalDto dto) {
        BatchLiveSignalStatus status;
        try {
            status = BatchLiveSignalStatus.valueOf(dto.status());
        } catch (IllegalArgumentException ex) {
            status = BatchLiveSignalStatus.UNAVAILABLE;
        }
        return new BatchLiveSignalView(
                dto.tagCode(),
                status,
                dto.valid(),
                dto.filteredValue(),
                dto.d1Value(),
                dto.d2Value(),
                dto.r2(),
                dto.sampleCount(),
                dto.minSamplesRequired(),
                dto.resetReason());
    }

    private static BatchRunProfileView toProfileView(BatchRun b) {
        return new BatchRunProfileView(
                b.id(),
                b.siteId(),
                b.lineId(),
                b.recipeVersionId(),
                b.batchCode(),
                b.status().name(),
                b.currentPhaseId(),
                b.startedAt(),
                b.endedAt());
    }

    private static RecipeVersionProfileView toVersionView(RecipeVersion v) {
        return new RecipeVersionProfileView(v.id(), v.recipeId(), v.versionNumber(), v.status().name());
    }

    private static RecipePhaseProfileView toPhaseView(RecipePhase p) {
        List<TargetSetpointView> setpoints = p.targetSetpoints() == null
                ? List.of()
                : p.targetSetpoints().stream().map(RecipeBatchProfileReadAdapter::toSetpointView).toList();
        return new RecipePhaseProfileView(
                p.id(),
                p.recipeVersionId(),
                p.sequenceOrder(),
                p.phaseCode(),
                p.name(),
                p.targetDurationSec(),
                setpoints,
                p.allowedManipulatedTags() == null ? List.of() : p.allowedManipulatedTags());
    }

    private static TargetSetpointView toSetpointView(TargetSetpoint sp) {
        return new TargetSetpointView(sp.tagCode(), sp.targetValue(), sp.tolerance(), sp.unit());
    }
}