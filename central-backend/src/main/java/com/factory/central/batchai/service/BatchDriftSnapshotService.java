package com.factory.central.batchai.service;

import com.factory.central.batchai.domain.BatchAiErrorCode;
import com.factory.central.batchai.domain.BatchAiException;
import com.factory.central.batchai.math.BatchDriftCalculator;
import com.factory.central.batchai.persistence.GoldenBatchProfileJdbcRepository;
import com.factory.central.batchai.persistence.GoldenBatchProfileRow;
import com.factory.central.batchai.web.dto.BatchDriftDtos.BatchDriftSnapshotResponse;
import com.factory.central.batchai.web.dto.BatchDriftDtos.MetricDriftDto;
import com.factory.central.batchai.web.dto.BatchDriftDtos.TagDriftDto;
import com.factory.central.batchai.web.dto.GoldenBatchProfileDtos.GoldenEnvelopesDto;
import com.factory.central.batchai.web.dto.GoldenBatchProfileDtos.PhaseEnvelopeDto;
import com.factory.central.batchai.web.dto.GoldenBatchProfileDtos.QuantileBandDto;
import com.factory.central.batchai.web.dto.GoldenBatchProfileDtos.TagEnvelopeDto;
import com.factory.central.cache.EdgeHealthCache;
import com.factory.central.cache.EdgeHealthEvaluator;
import com.factory.central.cache.EdgeHealthStatus;
import com.factory.central.cache.EdgeHealthView;
import com.factory.central.cache.LatestTagCache;
import com.factory.central.cache.LatestTagState;
import com.factory.central.cache.StalenessProperties;
import com.factory.central.cache.TagFreshness;
import com.factory.central.quality.QualityGate;
import com.factory.central.recipe.BatchExtractionSnapshot;
import com.factory.central.recipe.BatchLiveSignalStatus;
import com.factory.central.recipe.BatchLiveSignalView;
import com.factory.central.recipe.BatchProfileReadPort;
import com.factory.central.recipe.BatchRunProfileView;
import com.factory.central.recipe.PhaseIntervalView;
import com.factory.central.recipe.RecipePhaseProfileView;
import com.factory.central.registry.RegistryLivenessService;
import com.factory.central.registry.RegistryScopeLookup;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class BatchDriftSnapshotService {

    private final BatchProfileReadPort batchProfileReadPort;
    private final GoldenBatchProfileJdbcRepository profileRepository;
    private final GoldenProfileJsonMapper envelopeJsonMapper;
    private final RegistryLivenessService livenessService;
    private final RegistryScopeLookup registryScopeLookup;
    private final LatestTagCache latestTagCache;
    private final EdgeHealthCache edgeHealthCache;
    private final StalenessProperties stalenessProperties;
    private final Clock clock;

    public BatchDriftSnapshotService(
            BatchProfileReadPort batchProfileReadPort,
            GoldenBatchProfileJdbcRepository profileRepository,
            GoldenProfileJsonMapper envelopeJsonMapper,
            RegistryLivenessService livenessService,
            RegistryScopeLookup registryScopeLookup,
            LatestTagCache latestTagCache,
            EdgeHealthCache edgeHealthCache,
            StalenessProperties stalenessProperties,
            Clock clock) {
        this.batchProfileReadPort = batchProfileReadPort;
        this.profileRepository = profileRepository;
        this.envelopeJsonMapper = envelopeJsonMapper;
        this.livenessService = livenessService;
        this.registryScopeLookup = registryScopeLookup;
        this.latestTagCache = latestTagCache;
        this.edgeHealthCache = edgeHealthCache;
        this.stalenessProperties = stalenessProperties;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public Optional<BatchDriftSnapshotResponse> findSnapshotIfAvailable(UUID batchId) {
        BatchRunProfileView batch = batchProfileReadPort.findBatchRun(batchId).orElse(null);
        if (batch == null) {
            return Optional.empty();
        }
        if (!"RUNNING".equals(batch.status()) && !"PAUSED".equals(batch.status())) {
            return Optional.empty();
        }
        Optional<GoldenBatchProfileRow> golden =
                profileRepository.findActiveByRecipeVersion(batch.recipeVersionId());
        if (golden.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(buildSnapshot(batch, golden.get()));
    }

    @Transactional(readOnly = true)
    public BatchDriftSnapshotResponse snapshot(UUID batchId) {
        BatchRunProfileView batch = batchProfileReadPort
                .findBatchRun(batchId)
                .orElseThrow(() -> new BatchAiException(
                        BatchAiErrorCode.BATCH_NOT_FOUND, "Batch not found", HttpStatus.NOT_FOUND));
        if (!"RUNNING".equals(batch.status()) && !"PAUSED".equals(batch.status())) {
            throw new BatchAiException(
                    BatchAiErrorCode.BATCH_NOT_ACTIVE_FOR_DRIFT,
                    "Batch is not active for drift",
                    HttpStatus.CONFLICT);
        }
        GoldenBatchProfileRow golden = profileRepository
                .findActiveByRecipeVersion(batch.recipeVersionId())
                .orElseThrow(() -> new BatchAiException(
                        BatchAiErrorCode.NO_ACTIVE_GOLDEN_PROFILE,
                        "No active golden profile",
                        HttpStatus.NOT_FOUND));
        return buildSnapshot(batch, golden);
    }

    private BatchDriftSnapshotResponse buildSnapshot(BatchRunProfileView batch, GoldenBatchProfileRow golden) {
        GoldenEnvelopesDto envelopes = envelopeJsonMapper.read(golden.envelopesJson());
        Instant now = clock.instant();
        EdgeHealthView edge = EdgeHealthEvaluator.evaluateSite(
                edgeHealthCache.get(batch.siteId()).orElse(null), now, stalenessProperties);
        boolean edgeStale = edge.stale();
        String edgeStatus = edge.status().name();

        BatchExtractionSnapshot extraction = batchProfileReadPort
                .readExtractionSnapshot(batch.id())
                .orElseThrow();
        UUID currentPhaseId = batch.currentPhaseId();
        RecipePhaseProfileView currentPhase = batchProfileReadPort.listPhases(batch.recipeVersionId()).stream()
                .filter(p -> p.id().equals(currentPhaseId))
                .findFirst()
                .orElseThrow(() -> new BatchAiException(
                        BatchAiErrorCode.PHASE_NOT_FOUND, "Current phase not found", HttpStatus.NOT_FOUND));
        PhaseEnvelopeDto phaseEnvelope = envelopes.phases().stream()
                .filter(p -> p.phaseId().equals(currentPhaseId))
                .findFirst()
                .orElse(null);

        double phaseElapsedSec = phaseElapsed(extraction.intervals(), currentPhaseId, now);
        Double expectedDuration = expectedDuration(phaseEnvelope, currentPhase);
        Double progress = expectedDuration != null && expectedDuration > 0 ? phaseElapsedSec / expectedDuration : null;

        String topReason = topLevelSuppression(batch.status(), edge, phaseEnvelope);
        MetricDriftDto durationDrift = durationDrift(topReason, phaseElapsedSec, phaseEnvelope);

        Set<String> tagCodes =
                batchProfileReadPort.resolveTrackedTags(batch.siteId(), batch.lineId(), batch.recipeVersionId());
        Map<String, BatchLiveSignalView> signals = batchProfileReadPort.readLiveSignals(batch.id());
        List<TagDriftDto> tags = new ArrayList<>();
        for (String tagCode : tagCodes) {
            tags.add(evaluateTag(batch, tagCode, topReason, phaseEnvelope, signals.get(tagCode), edge, now));
        }
        tags.sort(Comparator.comparing(TagDriftDto::tagCode));

        boolean driftReliable = topReason == null && !tags.isEmpty() && tags.stream().allMatch(t -> "COMPUTED".equals(t.driftStatus()));
        String rollupReason = topReason;
        if (rollupReason == null) {
            rollupReason = tags.stream()
                    .filter(t -> !"COMPUTED".equals(t.driftStatus()))
                    .map(TagDriftDto::suppressedReason)
                    .filter(r -> r != null)
                    .findFirst()
                    .orElse(null);
        }

        return new BatchDriftSnapshotResponse(
                batch.id(),
                batch.siteId(),
                batch.lineId(),
                batch.recipeVersionId(),
                batch.status(),
                golden.id(),
                golden.name(),
                currentPhaseId,
                currentPhase.phaseCode(),
                currentPhase.sequenceOrder(),
                phaseElapsedSec,
                expectedDuration,
                progress,
                durationDrift,
                edgeStatus,
                edgeStale,
                driftReliable,
                driftReliable ? null : rollupReason,
                now,
                tags);
    }

    private TagDriftDto evaluateTag(
            BatchRunProfileView batch,
            String tagCode,
            String topReason,
            PhaseEnvelopeDto phaseEnvelope,
            BatchLiveSignalView signal,
            EdgeHealthView edge,
            Instant now) {
        boolean active = livenessService.isLive(batch.siteId(), batch.lineId(), tagCode);
        LatestTagState latest = latestTagCache.get(batch.siteId(), batch.lineId(), tagCode).orElse(null);
        TagFreshness freshness = latest == null
                ? new TagFreshness(null, true, TagFreshness.StaleReason.TAG_EXPIRED)
                : EdgeHealthEvaluator.evaluateTag(latest, edge, now, stalenessProperties);
        String unit = registryScopeLookup
                .findLineTagByCode(batch.siteId(), batch.lineId(), tagCode)
                .map(t -> t.unit())
                .orElse(null);
        TagEnvelopeDto env = phaseEnvelope == null || phaseEnvelope.tags() == null ? null : phaseEnvelope.tags().get(tagCode);

        if (topReason != null) {
            return suppressedTag(tagCode, unit, active, latest, freshness, signal, env, topReason);
        }
        if (!active) {
            return suppressedTag(tagCode, unit, active, latest, freshness, signal, env, "TAG_NOT_ACTIVE");
        }
        if (latest == null) {
            return noLiveTag(tagCode, unit, active, signal, env);
        }
        if (freshness.stale()) {
            String reason = freshness.staleReason() == null ? "TAG_EXPIRED" : freshness.staleReason();
            return suppressedTag(tagCode, unit, active, latest, freshness, signal, env, reason);
        }
        if (!QualityGate.requireGood(latest.quality())) {
            String q = latest.quality() == null ? "UNKNOWN" : latest.quality().trim().toUpperCase(Locale.ROOT);
            return suppressedTag(tagCode, unit, active, latest, freshness, signal, env, "QUALITY_" + q);
        }
        Double liveValue = numericValue(latest);
        if (liveValue == null) {
            return suppressedTag(tagCode, unit, active, latest, freshness, signal, env, "NON_FINITE_VALUE");
        }
        if (signal == null) {
            return suppressedTag(tagCode, unit, active, latest, freshness, null, env, "SIGNAL_UNAVAILABLE");
        }
        if (!signal.valid() || signal.status() != BatchLiveSignalStatus.VALID) {
            return suppressedTag(
                    tagCode, unit, active, latest, freshness, signal, env, "SIGNAL_" + signal.status().name());
        }
        boolean metricSuppressed = false;
        MetricDriftDto value =
                BatchDriftCalculator.computeMetric(liveValue, env == null ? null : env.value(), metricSuppressed);
        MetricDriftDto d1 =
                BatchDriftCalculator.computeMetric(signal.d1(), env == null ? null : env.d1(), metricSuppressed);
        MetricDriftDto d2 =
                BatchDriftCalculator.computeMetric(signal.d2(), env == null ? null : env.d2(), metricSuppressed);
        return new TagDriftDto(
                tagCode,
                unit,
                active,
                normalizedQuality(latest.quality()),
                freshness.ageMs(),
                freshness.stale(),
                freshness.staleReason(),
                signal.status().name(),
                signal.valid(),
                signal.sampleCount(),
                signal.minSamplesRequired(),
                signal.r2(),
                signal.resetReason(),
                "COMPUTED",
                null,
                value,
                d1,
                d2);
    }

    private TagDriftDto suppressedTag(
            String tagCode,
            String unit,
            boolean active,
            LatestTagState latest,
            TagFreshness freshness,
            BatchLiveSignalView signal,
            TagEnvelopeDto env,
            String reason) {
        Double live = latest == null ? null : numericValue(latest);
        MetricDriftDto suppressed = BatchDriftCalculator.computeMetric(live, null, true);
        return new TagDriftDto(
                tagCode,
                unit,
                active,
                latest == null ? null : normalizedQuality(latest.quality()),
                freshness == null ? null : freshness.ageMs(),
                freshness != null && freshness.stale(),
                freshness == null || freshness.staleReason() == null ? reason : freshness.staleReason(),
                signal == null ? BatchLiveSignalStatus.UNAVAILABLE.name() : signal.status().name(),
                signal != null && signal.valid(),
                signal == null ? 0 : signal.sampleCount(),
                signal == null ? 0 : signal.minSamplesRequired(),
                signal == null ? null : signal.r2(),
                signal == null ? null : signal.resetReason(),
                "SUPPRESSED",
                reason,
                suppressed,
                BatchDriftCalculator.computeMetric(signal == null ? null : signal.d1(), null, true),
                BatchDriftCalculator.computeMetric(signal == null ? null : signal.d2(), null, true));
    }

    private TagDriftDto noLiveTag(
            String tagCode, String unit, boolean active, BatchLiveSignalView signal, TagEnvelopeDto env) {
        return new TagDriftDto(
                tagCode,
                unit,
                active,
                null,
                null,
                false,
                null,
                signal == null ? BatchLiveSignalStatus.UNAVAILABLE.name() : signal.status().name(),
                signal != null && signal.valid(),
                signal == null ? 0 : signal.sampleCount(),
                signal == null ? 0 : signal.minSamplesRequired(),
                signal == null ? null : signal.r2(),
                signal == null ? null : signal.resetReason(),
                "NO_LIVE_DATA",
                "NO_LIVE_SAMPLE",
                BatchDriftCalculator.computeMetric(null, env == null ? null : env.value(), false),
                BatchDriftCalculator.computeMetric(signal == null ? null : signal.d1(), env == null ? null : env.d1(), false),
                BatchDriftCalculator.computeMetric(signal == null ? null : signal.d2(), env == null ? null : env.d2(), false));
    }

    private static String topLevelSuppression(String batchStatus, EdgeHealthView edge, PhaseEnvelopeDto phaseEnvelope) {
        if ("PAUSED".equals(batchStatus)) {
            return "BATCH_PAUSED";
        }
        if (edge.status() != EdgeHealthStatus.ONLINE) {
            return "EDGE_" + edge.status().name();
        }
        if (edge.stale()) {
            return "EDGE_STALE";
        }
        if (phaseEnvelope == null) {
            return "PHASE_ENVELOPE_MISSING";
        }
        return null;
    }

    private static MetricDriftDto durationDrift(String topReason, double elapsed, PhaseEnvelopeDto envelope) {
        if (topReason != null) {
            return BatchDriftCalculator.suppressedDuration();
        }
        QuantileBandDto band = envelope == null ? null : envelope.durationSec();
        return BatchDriftCalculator.computeMetric(elapsed, band, false);
    }

    private static double phaseElapsed(List<PhaseIntervalView> intervals, UUID phaseId, Instant now) {
        Instant start = intervals.stream()
                .filter(i -> i.phaseId().equals(phaseId))
                .map(PhaseIntervalView::windowStart)
                .min(Instant::compareTo)
                .orElse(now);
        return Math.max(0, Duration.between(start, now).toMillis()) / 1000.0;
    }

    private static Double expectedDuration(PhaseEnvelopeDto envelope, RecipePhaseProfileView phase) {
        if (envelope != null && envelope.durationSec() != null && envelope.durationSec().p50() != null) {
            return envelope.durationSec().p50();
        }
        return phase.targetDurationSec() == null ? null : phase.targetDurationSec().doubleValue();
    }

    private static Double numericValue(LatestTagState state) {
        Object v = state.value();
        if (v instanceof Number number) {
            double d = number.doubleValue();
            return Double.isFinite(d) ? d : null;
        }
        if (v instanceof String text) {
            try {
                double d = Double.parseDouble(text.trim());
                return Double.isFinite(d) ? d : null;
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        return null;
    }

    private static String normalizedQuality(String quality) {
        return quality == null ? null : quality.trim().toUpperCase(Locale.ROOT);
    }
}