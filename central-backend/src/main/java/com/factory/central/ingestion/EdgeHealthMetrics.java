package com.factory.central.ingestion;

import com.factory.central.cache.EdgeHealthCache;
import com.factory.central.cache.EdgeHealthEvaluator;
import com.factory.central.cache.EdgeHealthState;
import com.factory.central.cache.EdgeHealthStatus;
import com.factory.central.cache.EdgeHealthView;
import com.factory.central.cache.StalenessProperties;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Clock;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;

@Component
public class EdgeHealthMetrics {

    private final EdgeHealthCache edgeHealthCache;
    private final StalenessProperties stalenessProperties;
    private final Clock clock;
    private final MeterRegistry meterRegistry;
    private final Set<String> knownSites = ConcurrentHashMap.newKeySet();

    public EdgeHealthMetrics(
            MeterRegistry meterRegistry,
            EdgeHealthCache edgeHealthCache,
            StalenessProperties stalenessProperties,
            Clock clock) {
        this.meterRegistry = meterRegistry;
        this.edgeHealthCache = edgeHealthCache;
        this.stalenessProperties = stalenessProperties;
        this.clock = clock;
    }

    public void registerSite(String siteId) {
        if (siteId == null || siteId.isBlank() || !knownSites.add(siteId)) {
            return;
        }
        for (EdgeHealthStatus status : EdgeHealthStatus.values()) {
            Gauge.builder(
                            "edge.site.state",
                            this,
                            m -> m.isStatus(siteId, status) ? 1.0 : 0.0)
                    .tag("site", siteId)
                    .tag("status", status.name())
                    .description("Edge site health state indicator (1 when active)")
                    .register(meterRegistry);
        }
        Gauge.builder("edge.site.offline", this, m -> m.isStatus(siteId, EdgeHealthStatus.OFFLINE) ? 1.0 : 0.0)
                .tag("site", siteId)
                .description("Edge site offline (IDLE excluded)")
                .register(meterRegistry);
        Gauge.builder("edge.site.degraded", this, m -> m.isDegraded(siteId) ? 1.0 : 0.0)
                .tag("site", siteId)
                .description("Edge site BACKOFF or SECURITY_REJECTED")
                .register(meterRegistry);
        Gauge.builder("edge.site.buffer.depth", this, m -> (double) m.view(siteId).bufferedMessagesCount())
                .tag("site", siteId)
                .register(meterRegistry);
        Gauge.builder(
                        "edge.site.buffer.capacity",
                        this,
                        m -> {
                            Integer cap = m.view(siteId).bufferMaxCapacity();
                            return cap == null ? 0.0 : cap.doubleValue();
                        })
                .tag("site", siteId)
                .register(meterRegistry);
        Gauge.builder(
                        "edge.site.buffer.utilization.ratio",
                        this,
                        m -> {
                            Double pct = m.view(siteId).bufferUtilizationPercent();
                            return pct == null ? 0.0 : pct / 100.0;
                        })
                .tag("site", siteId)
                .register(meterRegistry);
        Gauge.builder("edge.site.buffer.dropped", this, m -> (double) m.view(siteId).bufferDroppedCount())
                .tag("site", siteId)
                .register(meterRegistry);
        Gauge.builder(
                        "edge.site.heartbeat.age.seconds",
                        this,
                        m -> {
                            Long ageMs = m.view(siteId).heartbeatAgeMs();
                            return ageMs == null ? 0.0 : ageMs / 1000.0;
                        })
                .tag("site", siteId)
                .register(meterRegistry);
    }

    private boolean isStatus(String siteId, EdgeHealthStatus expected) {
        return view(siteId).status() == expected;
    }

    private boolean isDegraded(String siteId) {
        EdgeHealthStatus s = view(siteId).status();
        return s == EdgeHealthStatus.BACKOFF || s == EdgeHealthStatus.SECURITY_REJECTED;
    }

  /** Package-visible for gauge callbacks. */
    EdgeHealthView view(String siteId) {
        return edgeHealthCache
                .get(siteId)
                .map(state -> EdgeHealthEvaluator.evaluateSite(state, clock.instant(), stalenessProperties))
                .orElse(EdgeHealthEvaluator.unknownView(siteId, clock.instant()));
    }
}