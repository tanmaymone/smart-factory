package com.factory.central.recipe.signal;

import com.factory.central.cache.EdgeHealthCache;
import com.factory.central.cache.EdgeHealthEvaluator;
import com.factory.central.cache.EdgeHealthListener;
import com.factory.central.cache.EdgeHealthStatus;
import com.factory.central.cache.EdgeHealthView;
import com.factory.central.cache.LatestTagCache;
import com.factory.central.cache.LatestTagState;
import com.factory.central.cache.StalenessProperties;
import com.factory.central.cache.TagFreshness;
import com.factory.central.ingestion.TelemetrySampleEvent;
import com.factory.central.ingestion.TelemetrySampleListener;
import com.factory.central.recipe.RecipeIdGenerator;
import com.factory.central.recipe.RecipeMetrics;
import com.factory.central.recipe.RecipeProperties;
import com.factory.central.recipe.domain.BatchRun;
import com.factory.central.recipe.domain.BatchRunStatus;
import com.factory.central.recipe.domain.RecipePhase;
import com.factory.central.recipe.rule.RecipeRuleEvalDispatcher;
import com.factory.central.recipe.persistence.BatchRunJdbcRepository;
import com.factory.central.recipe.persistence.RecipeJdbcRepository;
import com.factory.central.recipe.persistence.RecipeRuleJdbcRepository;
import com.factory.central.recipe.service.AutoCommandCircuitBreaker;
import com.factory.central.recipe.rule.DwellEpochRegistry;
import com.factory.central.recipe.rule.RuleEvalTaskFactory;
import com.factory.central.recipe.web.dto.BatchSignalDtos.BatchLiveSignalsResponse;
import com.factory.central.recipe.web.dto.BatchSignalDtos.TagLiveSignalDto;
import com.factory.central.registry.RegistryLivenessListener;
import com.factory.central.stream.BatchStreamEvent;
import com.factory.central.stream.BatchStreamSink;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.annotation.Lazy;
import org.springframework.context.event.EventListener;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import com.factory.central.recipe.domain.RecipeErrorCode;
import com.factory.central.recipe.domain.RecipeException;

@Service
public class BatchSignalEngine
        implements TelemetrySampleListener, EdgeHealthListener, RegistryLivenessListener {

    private final BatchRunJdbcRepository batchRepository;
    private final RecipeJdbcRepository recipeRepository;
    private final RecipeTrackedTagResolver tagResolver;
    private final RecipeProperties properties;
    private final RecipeIdGenerator idGenerator;
    private final BatchSignalMetricWriter metricWriter;
    private final BatchStreamSink batchStreamSink;
    private final LatestTagCache latestTagCache;
    private final EdgeHealthCache edgeHealthCache;
    private final StalenessProperties stalenessProperties;
    private final Clock clock;
    private final DerivativeMode defaultMode;
    private final RecipeRuleJdbcRepository ruleRepository;
    private final DwellEpochRegistry dwellEpochRegistry;
    private final RuleEvalTaskFactory ruleEvalTaskFactory;
    private final RecipeRuleEvalDispatcher ruleEvalDispatcher;
    private final AutoCommandCircuitBreaker circuitBreaker;
    private final RecipeMetrics recipeMetrics;

    private final ConcurrentHashMap<LineKey, ActiveBatchSignalContext> activeByLine = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<UUID, ActiveBatchSignalContext> activeByBatchId = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<LineKey, Object> lineLocks = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<LineKey, Long> lineResetSeq = new ConcurrentHashMap<>();
    private final AtomicLong lifecycleSeq = new AtomicLong();
    private final ConcurrentHashMap<String, PersistThrottle> persistThrottle = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<UUID, Long> lastSseMs = new ConcurrentHashMap<>();

    public BatchSignalEngine(
            BatchRunJdbcRepository batchRepository,
            RecipeJdbcRepository recipeRepository,
            RecipeTrackedTagResolver tagResolver,
            RecipeProperties properties,
            RecipeIdGenerator idGenerator,
            BatchSignalMetricWriter metricWriter,
            @Lazy BatchStreamSink batchStreamSink,
            LatestTagCache latestTagCache,
            EdgeHealthCache edgeHealthCache,
            StalenessProperties stalenessProperties,
            Clock clock,
            RecipeRuleJdbcRepository ruleRepository,
            DwellEpochRegistry dwellEpochRegistry,
            RuleEvalTaskFactory ruleEvalTaskFactory,
            @Lazy RecipeRuleEvalDispatcher ruleEvalDispatcher,
            AutoCommandCircuitBreaker circuitBreaker,
            @org.springframework.beans.factory.annotation.Autowired(required = false)
                    RecipeMetrics recipeMetrics) {
        this.batchRepository = batchRepository;
        this.recipeRepository = recipeRepository;
        this.tagResolver = tagResolver;
        this.properties = properties;
        this.idGenerator = idGenerator;
        this.metricWriter = metricWriter;
        this.batchStreamSink = batchStreamSink;
        this.latestTagCache = latestTagCache;
        this.edgeHealthCache = edgeHealthCache;
        this.stalenessProperties = stalenessProperties;
        this.clock = clock;
        this.defaultMode = DerivativeMode.fromConfig(properties.getSignal().getDefaultMode());
        this.ruleRepository = ruleRepository;
        this.dwellEpochRegistry = dwellEpochRegistry;
        this.ruleEvalTaskFactory = ruleEvalTaskFactory;
        this.ruleEvalDispatcher = ruleEvalDispatcher;
        this.circuitBreaker = circuitBreaker;
        this.recipeMetrics = recipeMetrics;
    }

    private void recordWindowResetIfPresent(String siteId, String lineId, String resetReason) {
        if (recipeMetrics == null || resetReason == null || resetReason.isBlank()) {
            return;
        }
        recipeMetrics.recordWindowReset(siteId, lineId, resetReason);
    }

    public long nextLifecycleSeq() {
        return lifecycleSeq.incrementAndGet();
    }

    @EventListener(ApplicationReadyEvent.class)
    public void hydrateRunningBatches() {
        for (BatchRun batch : batchRepository.findAllRunning()) {
            reconcileLine(batch.siteId(), batch.lineId(), 0L, false);
        }
    }

    public void reconcileLine(String siteId, String lineId, long seq, boolean forceResetWindows) {
        LineKey lineKey = new LineKey(siteId, lineId);
        Object lineLock = lineLocks.computeIfAbsent(lineKey, k -> new Object());
        synchronized (lineLock) {
            long lastReset = lineResetSeq.getOrDefault(lineKey, 0L);
            var running = batchRepository.findRunningBySiteAndLine(siteId, lineId);
            if (running.isEmpty()) {
                ActiveBatchSignalContext existing = activeByLine.remove(lineKey);
                if (existing != null) {
                    activeByBatchId.remove(existing.batchRunId());
                }
                lineResetSeq.put(lineKey, Math.max(lastReset, seq));
                return;
            }
            BatchRun run = running.get();
            ActiveBatchSignalContext existing = activeByLine.get(lineKey);
            boolean needReset = existing == null
                    || !existing.batchRunId().equals(run.id())
                    || (forceResetWindows && seq > lastReset);
            if (needReset) {
                if (existing != null) {
                    activeByBatchId.remove(existing.batchRunId());
                }
                List<RecipePhase> phases = recipeRepository.listPhases(run.recipeVersionId());
                var rules = ruleRepository.listEnabledForVersion(run.recipeVersionId());
                var tags = tagResolver.resolve(siteId, lineId, phases, rules);
                circuitBreaker.reconcileBatch(run.id());
                dwellEpochRegistry.resetLineDwell(lineKey);
                ActiveBatchSignalContext fresh = ActiveBatchSignalContext.fresh(
                        run.id(),
                        siteId,
                        lineId,
                        run.recipeVersionId(),
                        run.batchCode(),
                        run.currentPhaseId(),
                        tags,
                        defaultMode,
                        properties.getSignal());
                activeByLine.put(lineKey, fresh);
                activeByBatchId.put(run.id(), fresh);
                lineResetSeq.put(lineKey, Math.max(lastReset, seq));
            } else {
                if (!Objects.equals(existing.currentPhaseId(), run.currentPhaseId())) {
                    dwellEpochRegistry.resetLineDwell(lineKey);
                }
                existing.setCurrentPhaseId(run.currentPhaseId());
            }
        }
    }

    @Override
    public void onTelemetrySample(TelemetrySampleEvent event) {
        LineKey key = new LineKey(event.siteId(), event.lineId());
        ActiveBatchSignalContext ctx = activeByLine.get(key);
        if (ctx == null) {
            return;
        }
        TagSignalWindow window = ctx.windows().get(event.tagCode());
        if (window == null) {
            return;
        }
        TagSignalWindow.IngestGuardrails guardrails = buildGuardrails(event);
        TagSignalWindow.IngestOutcome outcome = window.ingest(event, guardrails);
        if (outcome.liveReplayIgnored()) {
            return;
        }
        if (outcome.statusOrValidityChanged() && outcome.resetReason() != null) {
            recordWindowResetIfPresent(ctx.siteId(), ctx.lineId(), outcome.resetReason());
        }
        String quality = event.quality() == null ? "" : event.quality().trim().toUpperCase();
        if ("BAD".equals(quality) || "UNCERTAIN".equals(quality)) {
            dwellEpochRegistry.resetTagDwell(key, event.tagCode());
        } else {
            submitRuleEval(ctx, key, event, window);
        }
        maybePersist(ctx, window);
        maybeEmitSse(ctx, outcome.statusOrValidityChanged());
    }

    private void submitRuleEval(
            ActiveBatchSignalContext ctx, LineKey key, TelemetrySampleEvent event, TagSignalWindow window) {
        Map<String, TagSignalSnapshot> snapshots = ctx.windows().values().stream()
                .collect(Collectors.toMap(TagSignalWindow::tagCode, TagSignalWindow::snapshot, (a, b) -> b));
        Double numeric = numericSample(event.value());
        var task = ruleEvalTaskFactory.capture(
                key,
                ctx.batchRunId(),
                ctx.recipeVersionId(),
                ctx.currentPhaseId(),
                ctx.batchCode(),
                ctx.siteId(),
                ctx.lineId(),
                event.tagCode(),
                numeric,
                event.quality(),
                event.sourceTimestamp() == null ? event.ingestedAt() : event.sourceTimestamp(),
                snapshots);
        ruleEvalDispatcher.submit(task);
    }

    private static Double numericSample(Object value) {
        if (value instanceof Number number) {
            double d = number.doubleValue();
            return Double.isFinite(d) ? d : null;
        }
        if (value instanceof String text) {
            try {
                double d = Double.parseDouble(text.trim());
                return Double.isFinite(d) ? d : null;
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        return null;
    }

    @Override
    public void onEdgeHealthUpdated(EdgeHealthView view) {
        if (view == null || view.status() == EdgeHealthStatus.ONLINE) {
            return;
        }
        String reason = "EDGE_" + view.status().name();
        for (ActiveBatchSignalContext ctx : activeByLine.values()) {
            if (!view.siteId().equals(ctx.siteId())) {
                continue;
            }
            dwellEpochRegistry.resetLineDwell(new LineKey(ctx.siteId(), ctx.lineId()));
            boolean any = false;
            for (TagSignalWindow w : ctx.windows().values()) {
                if (w.applyEdgeOrStale(reason, true)) {
                    recordWindowResetIfPresent(ctx.siteId(), ctx.lineId(), reason);
                }
                maybePersist(ctx, w);
                any = true;
            }
            if (any) {
                lastSseMs.remove(ctx.batchRunId());
                emitFullBatch(ctx);
            }
        }
    }

    @Override
    public void onScopeDemoted(String siteId, String lineId) {
        if (lineId != null) {
            dwellEpochRegistry.resetLineDwell(new LineKey(siteId, lineId));
        }
        for (ActiveBatchSignalContext ctx : activeByLine.values()) {
            if (!ctx.siteId().equals(siteId)) {
                continue;
            }
            if (lineId != null && !lineId.equals(ctx.lineId())) {
                continue;
            }
            resetAllTags(ctx, "TAG_NOT_ACTIVE", true);
        }
    }

    @Override
    public void onTagDemoted(String siteId, String lineId, String tagCode) {
        ActiveBatchSignalContext ctx = activeByLine.get(new LineKey(siteId, lineId));
        if (ctx == null) {
            return;
        }
        TagSignalWindow w = ctx.windows().get(tagCode);
        if (w == null) {
            return;
        }
        if (w.resetInPlace("TAG_NOT_ACTIVE")) {
            recordWindowResetIfPresent(ctx.siteId(), ctx.lineId(), "TAG_NOT_ACTIVE");
        }
        maybePersist(ctx, w);
        lastSseMs.remove(ctx.batchRunId());
        emitFullBatch(ctx);
    }

    public BatchLiveSignalsResponse getLiveSignals(UUID batchId, String tagCodeFilter) {
        BatchRun batch =
                batchRepository.findById(batchId).orElseThrow(() -> new RecipeException(
                        RecipeErrorCode.BATCH_RUN_NOT_FOUND, "Batch run not found", HttpStatus.NOT_FOUND));
        Instant now = clock.instant();
        boolean tracking = batch.status() == BatchRunStatus.RUNNING;
        ActiveBatchSignalContext ctx = activeByBatchId.get(batchId);
        EdgeHealthView siteHealth = siteHealth(batch.siteId(), now);
        List<TagLiveSignalDto> signals = new ArrayList<>();
        if (tracking && ctx != null) {
            for (TagSignalWindow w : ctx.windows().values()) {
                w.applyReadTimeGapExpiry(now, properties.getSignal().getMaxGapMs());
                applyReadStaleness(w, batch.siteId(), batch.lineId(), now);
                TagSignalSnapshot snap = w.snapshot();
                if (tagCodeFilter != null
                        && !tagCodeFilter.isBlank()
                        && !snap.tagCode().equalsIgnoreCase(tagCodeFilter.trim())) {
                    continue;
                }
                signals.add(toDto(snap));
            }
            signals.sort(Comparator.comparing(TagLiveSignalDto::tagCode, String.CASE_INSENSITIVE_ORDER));
        }
        return new BatchLiveSignalsResponse(
                batch.id(),
                batch.siteId(),
                batch.lineId(),
                batch.recipeVersionId(),
                batch.batchCode(),
                batch.status(),
                batch.currentPhaseId(),
                tracking && ctx != null,
                siteHealth == null ? EdgeHealthStatus.UNKNOWN.name() : siteHealth.status().name(),
                properties.getSignal().getWindowSec(),
                now,
                signals);
    }

    private void resetAllTags(ActiveBatchSignalContext ctx, String reason, boolean emit) {
        for (TagSignalWindow w : ctx.windows().values()) {
            if (w.resetInPlace(reason)) {
                recordWindowResetIfPresent(ctx.siteId(), ctx.lineId(), reason);
            }
            maybePersist(ctx, w);
        }
        if (emit) {
            lastSseMs.remove(ctx.batchRunId());
            emitFullBatch(ctx);
        }
    }

    private TagSignalWindow.IngestGuardrails buildGuardrails(TelemetrySampleEvent event) {
        Instant now = event.ingestedAt();
        EdgeHealthView site = siteHealth(event.siteId(), now);
        boolean edgeOnline = site != null && site.status() == EdgeHealthStatus.ONLINE;
        String edgeReason = site == null ? "EDGE_UNKNOWN" : "EDGE_" + site.status().name();
        boolean tagStale = false;
        String tagStaleReason = null;
        if (edgeOnline) {
            LatestTagState tag = latestTagCache
                    .get(event.siteId(), event.lineId(), event.tagCode())
                    .orElse(null);
            if (tag != null) {
                TagFreshness fresh = EdgeHealthEvaluator.evaluateTag(tag, site, now, stalenessProperties);
                tagStale = fresh.stale();
                tagStaleReason = fresh.staleReason();
            }
        }
        return new TagSignalWindow.IngestGuardrails(edgeOnline, edgeReason, tagStale, tagStaleReason);
    }

    private void applyReadStaleness(TagSignalWindow w, String siteId, String lineId, Instant now) {
        EdgeHealthView site = siteHealth(siteId, now);
        if (site == null || site.status() != EdgeHealthStatus.ONLINE) {
            w.applyEdgeOrStale("EDGE_" + (site == null ? "UNKNOWN" : site.status().name()), true);
            return;
        }
        TagSignalSnapshot snap = w.snapshot();
        LatestTagState tag = latestTagCache.get(siteId, lineId, snap.tagCode()).orElse(null);
        if (tag != null) {
            TagFreshness fresh = EdgeHealthEvaluator.evaluateTag(tag, site, now, stalenessProperties);
            if (fresh.stale()) {
                w.applyEdgeOrStale(fresh.staleReason(), true);
            }
        }
    }

    private EdgeHealthView siteHealth(String siteId, Instant now) {
        return edgeHealthCache
                .get(siteId)
                .map(s -> EdgeHealthEvaluator.evaluateSite(s, now, stalenessProperties))
                .orElse(EdgeHealthEvaluator.unknownView(siteId, now));
    }

    private void maybePersist(ActiveBatchSignalContext ctx, TagSignalWindow window) {
        TagSignalSnapshot snap = window.snapshot();
        if (snap.status() == SignalStatus.REPLAY) {
            return;
        }
        String key = ctx.batchRunId() + "|" + snap.tagCode();
        String status = snap.status().name();
        long nowMs = clock.instant().toEpochMilli();
        PersistThrottle prior = persistThrottle.get(key);
        boolean transition = prior == null || !status.equals(prior.status()) || prior.valid() != snap.valid();
        long minInterval = properties.getSignal().getPersistMinIntervalMs();
        if (!transition && prior != null && nowMs - prior.atMs() < minInterval) {
            return;
        }
        persistThrottle.put(key, new PersistThrottle(nowMs, status, snap.valid()));
        Instant capturedAt = snap.lastSampleAt() != null ? snap.lastSampleAt() : clock.instant();
        metricWriter.enqueue(new BatchSignalMetricRow(
                idGenerator.newId(),
                ctx.batchRunId(),
                ctx.siteId(),
                ctx.lineId(),
                snap.tagCode(),
                capturedAt,
                snap.filteredValue(),
                snap.d1Value(),
                snap.d2Value(),
                snap.r2(),
                snap.sampleCount(),
                snap.windowSec(),
                snap.valid()));
    }

    private void maybeEmitSse(ActiveBatchSignalContext ctx, boolean force) {
        long nowMs = clock.instant().toEpochMilli();
        if (!force) {
            Long last = lastSseMs.get(ctx.batchRunId());
            long min = properties.getSignal().getSseMinIntervalMs();
            if (last != null && nowMs - last < min) {
                return;
            }
        }
        lastSseMs.put(ctx.batchRunId(), nowMs);
        emitFullBatch(ctx);
    }

    private void emitFullBatch(ActiveBatchSignalContext ctx) {
        Instant now = clock.instant();
        for (TagSignalWindow w : ctx.windows().values()) {
            w.applyReadTimeGapExpiry(now, properties.getSignal().getMaxGapMs());
        }
        List<BatchStreamEvent.SignalSummary> summaries = new ArrayList<>();
        for (TagSignalWindow w : ctx.windows().values()) {
            TagSignalSnapshot s = w.snapshot();
            summaries.add(new BatchStreamEvent.SignalSummary(
                    s.tagCode(),
                    s.status().name(),
                    s.filteredValue(),
                    s.d1Value(),
                    s.d2Value(),
                    s.r2(),
                    s.sampleCount(),
                    s.windowSec(),
                    s.valid(),
                    s.resetReason()));
        }
        summaries.sort(Comparator.comparing(BatchStreamEvent.SignalSummary::tagCode, String.CASE_INSENSITIVE_ORDER));
        batchStreamSink.publishBatchEvent(
                BatchStreamEvent.signalUpdate(ctx.siteId(), ctx.lineId(), ctx.batchRunId(), now, summaries));
    }

    private static TagLiveSignalDto toDto(TagSignalSnapshot s) {
        return new TagLiveSignalDto(
                s.tagCode(),
                s.unit(),
                s.mode().name(),
                s.status().name(),
                s.filteredValue(),
                s.d1Value(),
                s.d2Value(),
                s.r2(),
                s.sampleCount(),
                s.minSamplesRequired(),
                s.windowSec(),
                s.valid(),
                s.lastSampleAt(),
                s.resetReason(),
                s.lastReplayAt(),
                s.replayCount());
    }

    private record PersistThrottle(long atMs, String status, boolean valid) {}
}