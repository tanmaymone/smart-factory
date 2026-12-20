package com.factory.central.stream;

import com.factory.central.cache.EdgeHealthCache;
import com.factory.central.cache.EdgeHealthEvaluator;
import com.factory.central.cache.EdgeHealthView;
import com.factory.central.cache.LatestTagCache;
import com.factory.central.cache.LatestTagState;
import com.factory.central.cache.StalenessProperties;
import com.factory.central.cache.TagFreshness;
import com.factory.central.registry.RegistryLivenessService;
import java.io.IOException;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;

final class StreamDispatch {

    private final LatestTagCache latestTagCache;
    private final EdgeHealthCache edgeHealthCache;
    private final StalenessProperties stalenessProperties;
    private final Clock clock;
    private final RegistryLivenessService livenessService;
    private final AtomicLong eventIds;
    private final Consumer<StreamSubscription> remove;

    StreamDispatch(
            LatestTagCache latestTagCache,
            EdgeHealthCache edgeHealthCache,
            StalenessProperties stalenessProperties,
            Clock clock,
            RegistryLivenessService livenessService,
            AtomicLong eventIds,
            Consumer<StreamSubscription> remove) {
        this.latestTagCache = latestTagCache;
        this.edgeHealthCache = edgeHealthCache;
        this.stalenessProperties = stalenessProperties;
        this.clock = clock;
        this.livenessService = livenessService;
        this.eventIds = eventIds;
        this.remove = remove;
    }

    void drain(StreamSubscription subscription) {
        StreamSession session = subscription.session();
        try {
            while (!subscription.isRemoved()) {
                boolean snapshot = subscription.takeSnapshot();
                boolean heartbeat = subscription.takeHeartbeat();
                LatestTagState tag = subscription.takePendingTag();
                LatestTagState alarm = subscription.takePendingAlarm();
                CommandUpdateEvent command = subscription.takePendingCommand();
                EdgeHealthView edge = subscription.takePendingEdge();
                RecipeStreamEvent recipeEvent = subscription.takeNextRecipeEvent();
                CriticalWriteUpdateEvent criticalWriteEvent = subscription.takeNextCriticalWriteEvent();
                if (!snapshot
                        && !heartbeat
                        && tag == null
                        && alarm == null
                        && command == null
                        && edge == null
                        && recipeEvent == null
                        && criticalWriteEvent == null) {
                    break;
                }
                if (snapshot) {
                    writeSnapshot(session, subscription);
                }
                if (heartbeat) {
                    session.sendComment("ping");
                }
                if (edge != null) {
                    session.sendEvent(nextId(), TelemetryStreamHub.EVENT_EDGE_STATUS, edge);
                }
                if (tag != null) {
                    sendTag(session, tag);
                }
                if (alarm != null) {
                    sendAlarm(session, alarm);
                }
                if (command != null) {
                    session.sendEvent(nextId(), TelemetryStreamHub.EVENT_COMMAND, command);
                }
                if (recipeEvent != null) {
                    session.sendEvent(nextId(), TelemetryStreamHub.EVENT_RECIPE, recipeEvent);
                }
                if (criticalWriteEvent != null) {
                    session.sendEvent(
                            nextId(), TelemetryStreamHub.EVENT_CRITICAL_WRITE, criticalWriteEvent);
                }
            }
        } catch (IOException | RuntimeException ex) {
            remove.accept(subscription);
        }
    }

    private void writeSnapshot(StreamSession session, StreamSubscription subscription) throws IOException {
        session.sendComment("connected");
        Instant now = clock.instant();
        EdgeHealthView site = siteView(subscription.siteId(), now);
        if (site != null) {
            session.sendEvent(nextId(), TelemetryStreamHub.EVENT_EDGE_STATUS, site);
        }
        List<LatestTagState> latest = livenessService.filterLive(
                latestTagCache.find(subscription.siteId(), subscription.lineId(), null));
        for (LatestTagState state : latest) {
            sendTag(session, state, now);
        }
        List<LatestTagState> alarms = livenessService.filterLive(
                latestTagCache.findAlarms(subscription.siteId(), subscription.lineId()));
        for (LatestTagState state : alarms) {
            sendAlarm(session, state, now);
        }
    }

    private void sendTag(StreamSession session, LatestTagState state) throws IOException {
        sendTag(session, state, clock.instant());
    }

    private void sendTag(StreamSession session, LatestTagState state, Instant now) throws IOException {
        session.sendEvent(
                nextId(),
                TelemetryStreamHub.EVENT_TAG_UPDATE,
                StreamTagStatePayload.from(state, freshnessFor(state, now)));
    }

    private void sendAlarm(StreamSession session, LatestTagState state) throws IOException {
        sendAlarm(session, state, clock.instant());
    }

    private void sendAlarm(StreamSession session, LatestTagState state, Instant now) throws IOException {
        session.sendEvent(
                nextId(),
                TelemetryStreamHub.EVENT_ALARM,
                StreamTagStatePayload.from(state, freshnessFor(state, now)));
    }

    private TagFreshness freshnessFor(LatestTagState state, Instant now) {
        EdgeHealthView site =
                edgeHealthCache
                        .get(state.siteId())
                        .map(s -> EdgeHealthEvaluator.evaluateSite(s, now, stalenessProperties))
                        .orElse(EdgeHealthEvaluator.unknownView(state.siteId(), now));
        return EdgeHealthEvaluator.evaluateTag(state, site, now, stalenessProperties);
    }

    private EdgeHealthView siteView(String siteId, Instant now) {
        if (siteId == null) {
            return null;
        }
        return edgeHealthCache
                .get(siteId)
                .map(state -> EdgeHealthEvaluator.evaluateSite(state, now, stalenessProperties))
                .orElse(null);
    }

    private String nextId() {
        return Long.toString(eventIds.incrementAndGet());
    }
}