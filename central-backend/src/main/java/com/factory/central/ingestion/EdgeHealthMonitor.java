package com.factory.central.ingestion;

import com.factory.central.cache.EdgeHealthCache;
import com.factory.central.cache.EdgeHealthEvaluator;
import com.factory.central.cache.EdgeHealthListener;
import com.factory.central.cache.EdgeHealthState;
import com.factory.central.cache.EdgeHealthStatus;
import com.factory.central.cache.EdgeHealthView;
import com.factory.central.cache.StalenessProperties;
import com.factory.central.cache.TelemetryStreamSink;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.beans.factory.annotation.Autowired;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class EdgeHealthMonitor {

    private static final Logger log = LoggerFactory.getLogger(EdgeHealthMonitor.class);

    private final EdgeHealthCache edgeHealthCache;
    private final TelemetryStreamSink streamSink;
    private final StalenessProperties stalenessProperties;
    private final EdgeHealthMetrics edgeHealthMetrics;
    private final Clock clock;
    private final Map<String, EdgeHealthStatus> lastEmitted = new ConcurrentHashMap<>();
    private final List<EdgeHealthListener> edgeHealthListeners;

    public EdgeHealthMonitor(
            EdgeHealthCache edgeHealthCache,
            TelemetryStreamSink streamSink,
            StalenessProperties stalenessProperties,
            EdgeHealthMetrics edgeHealthMetrics,
            Clock clock) {
        this(edgeHealthCache, streamSink, stalenessProperties, edgeHealthMetrics, clock, List.of());
    }

    @Autowired
    public EdgeHealthMonitor(
            EdgeHealthCache edgeHealthCache,
            TelemetryStreamSink streamSink,
            StalenessProperties stalenessProperties,
            EdgeHealthMetrics edgeHealthMetrics,
            Clock clock,
            List<EdgeHealthListener> edgeHealthListeners) {
        this.edgeHealthCache = edgeHealthCache;
        this.streamSink = streamSink;
        this.stalenessProperties = stalenessProperties;
        this.edgeHealthMetrics = edgeHealthMetrics;
        this.clock = clock;
        this.edgeHealthListeners = edgeHealthListeners == null ? List.of() : List.copyOf(edgeHealthListeners);
    }

    @Scheduled(fixedDelayString = "${app.staleness.sweep-interval-ms:5000}")
    void checkStaleness() {
        sweep(clock.instant());
    }

    /** Package-visible for deterministic tests (SF-M44). */
    void sweep(Instant now) {
        for (EdgeHealthState state : edgeHealthCache.findAll()) {
            edgeHealthMetrics.registerSite(state.siteId());
            EdgeHealthView view = EdgeHealthEvaluator.evaluateSite(state, now, stalenessProperties);
            EdgeHealthStatus previous = lastEmitted.get(state.siteId());
            if (previous != view.status()) {
                lastEmitted.put(state.siteId(), view.status());
                streamSink.publishEdgeStatus(view);
                notifyEdgeHealthListeners(view);
                log.info(
                        "EDGE health transition site={} {} -> {}",
                        state.siteId(),
                        previous,
                        view.status());
            }
        }
    }

    private void notifyEdgeHealthListeners(EdgeHealthView view) {
        for (EdgeHealthListener listener : edgeHealthListeners) {
            try {
                listener.onEdgeHealthUpdated(view);
            } catch (Exception ex) {
                log.warn(
                        "EdgeHealthListener failed site={}: {}",
                        view.siteId(),
                        ex.getMessage());
            }
        }
    }
}