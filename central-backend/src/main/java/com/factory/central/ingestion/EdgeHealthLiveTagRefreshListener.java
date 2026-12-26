package com.factory.central.ingestion;

import com.factory.central.cache.EdgeHealthListener;
import com.factory.central.cache.EdgeHealthStatus;
import com.factory.central.cache.EdgeHealthView;
import com.factory.central.cache.LatestTagCache;
import com.factory.central.cache.LatestTagState;
import com.factory.central.cache.TelemetryStreamSink;
import com.factory.central.registry.RegistryLivenessService;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * After central or edge recovery, {@link EdgeHealthView} may flip to ONLINE while UIs still hold
 * {@code stale} from the last {@code TAG_UPDATE}. Re-broadcast latest cache rows so SSE/REST
 * freshness catches up without waiting for the next COV sample.
 */
@Component
public class EdgeHealthLiveTagRefreshListener implements EdgeHealthListener {

    private static final Logger log = LoggerFactory.getLogger(EdgeHealthLiveTagRefreshListener.class);

    private final LatestTagCache latestTagCache;
    private final RegistryLivenessService livenessService;
    private final LatestTagCacheHydrationService cacheHydrationService;
    private final TelemetryStreamSink streamSink;
    private final Map<String, EdgeHealthStatus> lastStatus = new ConcurrentHashMap<>();

    public EdgeHealthLiveTagRefreshListener(
            LatestTagCache latestTagCache,
            RegistryLivenessService livenessService,
            LatestTagCacheHydrationService cacheHydrationService,
            TelemetryStreamSink streamSink) {
        this.latestTagCache = latestTagCache;
        this.livenessService = livenessService;
        this.cacheHydrationService = cacheHydrationService;
        this.streamSink = streamSink;
    }

    @Override
    public void onEdgeHealthUpdated(EdgeHealthView view) {
        if (view == null || view.siteId() == null || view.siteId().isBlank()) {
            return;
        }
        String siteId = view.siteId();
        EdgeHealthStatus previous = lastStatus.put(siteId, view.status());
        if (previous == view.status()) {
            return;
        }
        if (!shouldRefreshLiveTags(previous, view.status())) {
            return;
        }
        int hydrated = cacheHydrationService.hydrateMissingForSite(siteId);
        int refreshed = 0;
        for (LatestTagState state : livenessService.filterLive(latestTagCache.find(siteId, null, null))) {
            streamSink.publishTag(state);
            refreshed++;
        }
        if (hydrated > 0 || refreshed > 0) {
            log.info(
                    "Refreshed live tag SSE after edge recovery site={} {} -> {} hydrated={} tags={}",
                    siteId,
                    previous,
                    view.status(),
                    hydrated,
                    refreshed);
        }
    }

    private static boolean shouldRefreshLiveTags(EdgeHealthStatus previous, EdgeHealthStatus next) {
        if (next != EdgeHealthStatus.ONLINE && next != EdgeHealthStatus.IDLE) {
            return false;
        }
        if (previous == null) {
            return true;
        }
        return previous == EdgeHealthStatus.OFFLINE
                || previous == EdgeHealthStatus.BACKOFF
                || previous == EdgeHealthStatus.SECURITY_REJECTED
                || previous == EdgeHealthStatus.UNKNOWN;
    }
}