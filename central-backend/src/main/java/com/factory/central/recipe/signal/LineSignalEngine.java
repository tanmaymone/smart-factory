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
import com.factory.central.recipe.RecipeMetrics;
import com.factory.central.recipe.RecipeProperties;
import com.factory.central.recipe.domain.Recipe;
import com.factory.central.recipe.domain.RecipeVersion;
import com.factory.central.recipe.persistence.RecipeJdbcRepository;
import com.factory.central.recipe.rule.DwellEpochRegistry;
import com.factory.central.recipe.rule.RecipeDwellTracker;
import com.factory.central.recipe.rule.RecipeEvalDispatcher;
import com.factory.central.recipe.rule.RecipeEvalTaskFactory;
import com.factory.central.recipe.rule.ast.RuleAstValidator;
import com.factory.central.recipe.web.dto.RecipeDtos.LiveSignalDto;
import com.factory.central.recipe.web.dto.RecipeDtos.LiveSignalsResponse;
import com.factory.central.registry.RegistryLivenessListener;
import com.factory.central.stream.RecipeStreamEvent;
import com.factory.central.stream.RecipeStreamSink;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.annotation.Lazy;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class LineSignalEngine implements TelemetrySampleListener, EdgeHealthListener, RegistryLivenessListener {

    private final RecipeJdbcRepository recipeRepository;
    private final RecipeTrackedTagResolver tagResolver;
    private final RecipeProperties properties;
    private final RecipeStreamSink recipeStreamSink;
    private final LatestTagCache latestTagCache;
    private final EdgeHealthCache edgeHealthCache;
    private final StalenessProperties stalenessProperties;
    private final Clock clock;
    private final DerivativeMode defaultMode;
    private final DwellEpochRegistry dwellEpochRegistry;
    private final RecipeDwellTracker dwellTracker;
    private final RecipeEvalTaskFactory evalTaskFactory;
    private final RecipeEvalDispatcher evalDispatcher;
    private final RuleAstValidator astValidator;
    private final RecipeMetrics recipeMetrics;
    private final TransactionTemplate transactionTemplate;

    private final ConcurrentHashMap<LineKey, ActiveLineSignalContext> activeByLine = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<LineKey, Object> lineLocks = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<LineKey, Long> lastSseMs = new ConcurrentHashMap<>();

    public LineSignalEngine(
            RecipeJdbcRepository recipeRepository,
            RecipeTrackedTagResolver tagResolver,
            RecipeProperties properties,
            @Lazy RecipeStreamSink recipeStreamSink,
            LatestTagCache latestTagCache,
            EdgeHealthCache edgeHealthCache,
            StalenessProperties stalenessProperties,
            Clock clock,
            DwellEpochRegistry dwellEpochRegistry,
            RecipeDwellTracker dwellTracker,
            RecipeEvalTaskFactory evalTaskFactory,
            @Lazy RecipeEvalDispatcher evalDispatcher,
            RuleAstValidator astValidator,
            RecipeMetrics recipeMetrics,
            PlatformTransactionManager transactionManager) {
        this.recipeRepository = recipeRepository;
        this.tagResolver = tagResolver;
        this.properties = properties;
        this.recipeStreamSink = recipeStreamSink;
        this.latestTagCache = latestTagCache;
        this.edgeHealthCache = edgeHealthCache;
        this.stalenessProperties = stalenessProperties;
        this.clock = clock;
        this.defaultMode = DerivativeMode.fromConfig(properties.getSignal().getDefaultMode());
        this.dwellEpochRegistry = dwellEpochRegistry;
        this.dwellTracker = dwellTracker;
        this.evalTaskFactory = evalTaskFactory;
        this.evalDispatcher = evalDispatcher;
        this.astValidator = astValidator;
        this.recipeMetrics = recipeMetrics;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
    }

    @EventListener(ApplicationReadyEvent.class)
    public void hydrateLiveRecipes() {
        Set<LineKey> lines = new HashSet<>();
        for (Recipe recipe : recipeRepository.listAllLive()) {
            lines.add(new LineKey(recipe.siteId(), recipe.lineId()));
        }
        for (LineKey key : lines) {
            reconcileLine(key.siteId(), key.lineId());
        }
    }

    public void reconcileLine(String siteId, String lineId) {
        LineKey lineKey = new LineKey(siteId, lineId);
        Object lineLock = lineLocks.computeIfAbsent(lineKey, k -> new Object());
        synchronized (lineLock) {
            List<Recipe> live = recipeRepository.listLiveBySiteLine(siteId, lineId);
            ActiveLineSignalContext existing = activeByLine.get(lineKey);
            if (live.isEmpty()) {
                if (existing != null) {
                    for (UUID recipeId : existing.liveRecipes().keySet()) {
                        dwellTracker.resetRecipe(recipeId);
                    }
                    activeByLine.remove(lineKey);
                }
                return;
            }
            List<ActiveLineSignalContext.LiveRecipe> nextLive = new ArrayList<>();
            List<RecipeVersion> versions = new ArrayList<>();
            for (Recipe recipe : live) {
                if (recipe.liveVersionId() == null) {
                    continue;
                }
                RecipeVersion version = recipeRepository.findVersion(recipe.liveVersionId()).orElse(null);
                if (version == null) {
                    continue;
                }
                nextLive.add(new ActiveLineSignalContext.LiveRecipe(
                        recipe.id(), recipe.liveVersionId(), recipe.liveEpoch(), recipe.code()));
                versions.add(version);
            }
            if (nextLive.isEmpty()) {
                activeByLine.remove(lineKey);
                return;
            }
            var tags = tagResolver.resolve(siteId, lineId, versions);
            int cap = properties.getSignal().getMaxTrackedTagsPerLine();
            if (tags.size() > cap) {
                tags = tags.subList(0, cap);
            }
            boolean replace = existing == null || liveSetChanged(existing, nextLive);
            if (replace) {
                if (existing != null) {
                    for (ActiveLineSignalContext.LiveRecipe prior : existing.liveRecipes().values()) {
                        ActiveLineSignalContext.LiveRecipe next = nextLive.stream()
                                .filter(r -> r.recipeId().equals(prior.recipeId()))
                                .findFirst()
                                .orElse(null);
                        if (next == null
                                || !Objects.equals(next.liveVersionId(), prior.liveVersionId())
                                || next.liveEpoch() != prior.liveEpoch()) {
                            dwellTracker.resetRecipe(prior.recipeId());
                        }
                    }
                    dwellEpochRegistry.resetLineDwell(lineKey);
                }
                activeByLine.put(
                        lineKey,
                        ActiveLineSignalContext.fresh(
                                siteId, lineId, nextLive, tags, defaultMode, properties.getSignal()));
            }
        }
    }

    public ActiveLineSignalContext context(String siteId, String lineId) {
        return activeByLine.get(new LineKey(siteId, lineId));
    }

    @Override
    public void onTelemetrySample(TelemetrySampleEvent event) {
        LineKey key = new LineKey(event.siteId(), event.lineId());
        ActiveLineSignalContext ctx = activeByLine.get(key);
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
            recipeMetrics.recordWindowReset(ctx.siteId(), ctx.lineId(), outcome.resetReason());
        }
        String quality = event.quality() == null ? "" : event.quality().trim().toUpperCase();
        if ("BAD".equals(quality) || "UNCERTAIN".equals(quality)) {
            dwellEpochRegistry.resetTagDwell(key, event.tagCode());
        } else {
            submitEval(ctx, key, event);
        }
        maybeEmitSse(ctx, outcome.statusOrValidityChanged());
    }

    private void submitEval(ActiveLineSignalContext ctx, LineKey key, TelemetrySampleEvent event) {
        Map<String, TagSignalSnapshot> snapshots = ctx.windows().values().stream()
                .collect(Collectors.toMap(TagSignalWindow::tagCode, TagSignalWindow::snapshot, (a, b) -> b));
        Double numeric = numericSample(event.value());
        Instant ts = event.sourceTimestamp() == null ? event.ingestedAt() : event.sourceTimestamp();
        for (ActiveLineSignalContext.LiveRecipe live : ctx.liveRecipes().values()) {
            RecipeVersion version = recipeRepository.findVersion(live.liveVersionId()).orElse(null);
            if (version == null || version.condition() == null) {
                continue;
            }
            if (!referencesTag(version, event.tagCode())) {
                continue;
            }
            evalDispatcher.submit(evalTaskFactory.capture(
                    key,
                    live.recipeId(),
                    live.liveVersionId(),
                    live.liveEpoch(),
                    live.code(),
                    ctx.siteId(),
                    ctx.lineId(),
                    event.tagCode(),
                    numeric,
                    event.quality(),
                    ts,
                    snapshots));
        }
    }

    private boolean referencesTag(RecipeVersion version, String tagCode) {
        if (version.condition() != null
                && astValidator.referencedTagCodes(version.condition()).stream()
                        .anyMatch(t -> t.equalsIgnoreCase(tagCode))) {
            return true;
        }
        return version.action() != null
                && version.action().targetTagCode() != null
                && version.action().targetTagCode().equalsIgnoreCase(tagCode);
    }

    @Override
    public void onEdgeHealthUpdated(EdgeHealthView view) {
        if (view == null || view.status() == EdgeHealthStatus.ONLINE) {
            return;
        }
        String reason = "EDGE_" + view.status().name();
        for (ActiveLineSignalContext ctx : activeByLine.values()) {
            if (!view.siteId().equals(ctx.siteId())) {
                continue;
            }
            dwellEpochRegistry.resetLineDwell(new LineKey(ctx.siteId(), ctx.lineId()));
            for (TagSignalWindow w : ctx.windows().values()) {
                if (w.applyEdgeOrStale(reason, true)) {
                    recipeMetrics.recordWindowReset(ctx.siteId(), ctx.lineId(), reason);
                }
            }
            lastSseMs.remove(new LineKey(ctx.siteId(), ctx.lineId()));
            emitSignals(ctx);
        }
    }

    @Override
    public void onScopeDemoted(String siteId, String lineId) {
        persistDemotion(siteId, lineId, null, lineId == null ? "LINE_NOT_ACTIVE" : "LINE_NOT_ACTIVE");
    }

    @Override
    public void onTagDemoted(String siteId, String lineId, String tagCode) {
        persistDemotion(siteId, lineId, tagCode, "TAG_NOT_ACTIVE");
    }

    private void persistDemotion(String siteId, String lineId, String tagCode, String reason) {
        transactionTemplate.executeWithoutResult(status -> {
            List<Recipe> live = lineId == null
                    ? recipeRepository.listAllLive().stream()
                            .filter(r -> siteId.equals(r.siteId()))
                            .toList()
                    : recipeRepository.listLiveBySiteLine(siteId, lineId);
            Instant now = clock.instant();
            Set<LineKey> affected = new HashSet<>();
            List<Recipe> demoted = new java.util.ArrayList<>();
            for (Recipe recipe : live) {
                if (tagCode != null && recipe.liveVersionId() != null) {
                    RecipeVersion version = recipeRepository.findVersion(recipe.liveVersionId()).orElse(null);
                    if (version == null || !referencesTag(version, tagCode)) {
                        continue;
                    }
                }
                recipeRepository.lockRecipeForUpdate(recipe.id());
                recipeRepository.clearLive(recipe.id(), reason, "system:registry", now);
                affected.add(new LineKey(recipe.siteId(), recipe.lineId()));
                demoted.add(recipe);
            }
            afterCommit(() -> {
                for (Recipe recipe : demoted) {
                    recipeStreamSink.publishRecipeEvent(RecipeStreamEvent.liveChanged(
                            recipe.siteId(), recipe.lineId(), recipe.id(), recipe.liveVersionId(), false, reason));
                }
                for (LineKey key : affected) {
                    reconcileLine(key.siteId(), key.lineId());
                }
            });
        });
    }

    private static void afterCommit(Runnable action) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    action.run();
                }
            });
            return;
        }
        action.run();
    }

    public LiveSignalsResponse getLiveSignals(String siteId, String lineId) {
        Instant now = clock.instant();
        ActiveLineSignalContext ctx = activeByLine.get(new LineKey(siteId, lineId));
        List<LiveSignalDto> signals = new ArrayList<>();
        if (ctx != null) {
            for (TagSignalWindow w : ctx.windows().values()) {
                w.applyReadTimeGapExpiry(now, properties.getSignal().getMaxGapMs());
                applyReadStaleness(w, siteId, lineId, now);
                TagSignalSnapshot snap = w.snapshot();
                signals.add(new LiveSignalDto(
                        snap.tagCode(),
                        snap.unit(),
                        snap.status().name(),
                        snap.filteredValue(),
                        snap.d1Value(),
                        snap.d2Value(),
                        snap.r2(),
                        snap.sampleCount(),
                        snap.windowSec(),
                        snap.valid(),
                        snap.lastSampleAt(),
                        snap.resetReason()));
            }
            signals.sort(Comparator.comparing(LiveSignalDto::tagCode, String.CASE_INSENSITIVE_ORDER));
        }
        return new LiveSignalsResponse(siteId, lineId, now, signals);
    }

    private static boolean liveSetChanged(
            ActiveLineSignalContext existing, List<ActiveLineSignalContext.LiveRecipe> nextLive) {
        if (existing.liveRecipes().size() != nextLive.size()) {
            return true;
        }
        for (ActiveLineSignalContext.LiveRecipe next : nextLive) {
            ActiveLineSignalContext.LiveRecipe prior = existing.liveRecipes().get(next.recipeId());
            if (prior == null
                    || !Objects.equals(prior.liveVersionId(), next.liveVersionId())
                    || prior.liveEpoch() != next.liveEpoch()) {
                return true;
            }
        }
        return false;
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

    private void maybeEmitSse(ActiveLineSignalContext ctx, boolean force) {
        LineKey key = new LineKey(ctx.siteId(), ctx.lineId());
        long nowMs = clock.instant().toEpochMilli();
        if (!force) {
            Long last = lastSseMs.get(key);
            long min = properties.getSignal().getSseMinIntervalMs();
            if (last != null && nowMs - last < min) {
                return;
            }
        }
        lastSseMs.put(key, nowMs);
        emitSignals(ctx);
    }

    private void emitSignals(ActiveLineSignalContext ctx) {
        Instant now = clock.instant();
        List<RecipeStreamEvent.SignalSummary> summaries = new ArrayList<>();
        for (TagSignalWindow w : ctx.windows().values()) {
            w.applyReadTimeGapExpiry(now, properties.getSignal().getMaxGapMs());
            TagSignalSnapshot s = w.snapshot();
            summaries.add(new RecipeStreamEvent.SignalSummary(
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
        summaries.sort(Comparator.comparing(RecipeStreamEvent.SignalSummary::tagCode, String.CASE_INSENSITIVE_ORDER));
        recipeStreamSink.publishRecipeEvent(
                RecipeStreamEvent.signalUpdate(ctx.siteId(), ctx.lineId(), now, summaries));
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
}
