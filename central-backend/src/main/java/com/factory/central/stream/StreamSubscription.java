package com.factory.central.stream;

import com.factory.central.cache.EdgeHealthView;
import com.factory.central.cache.LatestTagState;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.ReentrantLock;

final class StreamSubscription {

    static final int MAX_BATCH_EVENTS = 32;
    static final int MAX_CRITICAL_WRITE_EVENTS = 32;

    private final StreamSession session;
    private final String siteId;
    private final String lineId;
    private final AtomicReference<LatestTagState> pendingTag = new AtomicReference<>();
    private final AtomicReference<LatestTagState> pendingAlarm = new AtomicReference<>();
    private final AtomicReference<CommandUpdateEvent> pendingCommand = new AtomicReference<>();
    private final AtomicReference<EdgeHealthView> pendingEdge = new AtomicReference<>();
    private final AtomicBoolean heartbeatRequested = new AtomicBoolean(false);
    private final AtomicBoolean snapshotRequested = new AtomicBoolean(false);
    private final AtomicBoolean removed = new AtomicBoolean(false);
    private final ReentrantLock sendLock = new ReentrantLock();
    private final Deque<BatchStreamEvent> pendingBatchEvents = new ArrayDeque<>();
    private final Deque<CriticalWriteUpdateEvent> pendingCriticalWriteEvents = new ArrayDeque<>();
    private final Object batchQueueLock = new Object();
    private final Object criticalQueueLock = new Object();

    StreamSubscription(StreamSession session, String siteId, String lineId) {
        this.session = session;
        this.siteId = blankToNull(siteId);
        this.lineId = blankToNull(lineId);
    }

    StreamSession session() {
        return session;
    }

    String siteId() {
        return siteId;
    }

    String lineId() {
        return lineId;
    }

    boolean matches(String eventSiteId, String eventLineId) {
        if (siteId != null && !siteId.equals(eventSiteId)) {
            return false;
        }
        return lineId == null || lineId.equals(eventLineId);
    }

    boolean matchesSite(String eventSiteId) {
        return siteId == null || siteId.equals(eventSiteId);
    }

    void setPendingTag(LatestTagState state) {
        pendingTag.set(state);
    }

    void setPendingAlarm(LatestTagState state) {
        pendingAlarm.set(state);
    }

    void setPendingCommand(CommandUpdateEvent event) {
        pendingCommand.set(event);
    }

    void setPendingEdge(EdgeHealthView view) {
        pendingEdge.set(view);
    }

    void enqueueBatchEvent(BatchStreamEvent event) {
        synchronized (batchQueueLock) {
            if (BatchStreamEvent.EventType.SIGNAL_UPDATE.equals(event.eventType())) {
                UUID batchRunId = event.batchRunId();
                for (BatchStreamEvent queued : pendingBatchEvents) {
                    if (BatchStreamEvent.EventType.SIGNAL_UPDATE.equals(queued.eventType())
                            && queued.batchRunId().equals(batchRunId)) {
                        pendingBatchEvents.remove(queued);
                        break;
                    }
                }
            }
            while (pendingBatchEvents.size() >= MAX_BATCH_EVENTS) {
                boolean removed = false;
                for (BatchStreamEvent queued : pendingBatchEvents) {
                    if (BatchStreamEvent.EventType.SIGNAL_UPDATE.equals(queued.eventType())) {
                        pendingBatchEvents.remove(queued);
                        removed = true;
                        break;
                    }
                }
                if (!removed) {
                    pendingBatchEvents.pollFirst();
                }
            }
            pendingBatchEvents.addLast(event);
        }
    }

    BatchStreamEvent takeNextBatchEvent() {
        synchronized (batchQueueLock) {
            return pendingBatchEvents.pollFirst();
        }
    }

    void enqueueCriticalWriteEvent(CriticalWriteUpdateEvent event) {
        synchronized (criticalQueueLock) {
            while (pendingCriticalWriteEvents.size() >= MAX_CRITICAL_WRITE_EVENTS) {
                pendingCriticalWriteEvents.pollFirst();
            }
            pendingCriticalWriteEvents.addLast(event);
        }
    }

    CriticalWriteUpdateEvent takeNextCriticalWriteEvent() {
        synchronized (criticalQueueLock) {
            return pendingCriticalWriteEvents.pollFirst();
        }
    }

    void requestHeartbeat() {
        heartbeatRequested.set(true);
    }

    void requestSnapshot() {
        snapshotRequested.set(true);
    }

    LatestTagState takePendingTag() {
        return pendingTag.getAndSet(null);
    }

    LatestTagState takePendingAlarm() {
        return pendingAlarm.getAndSet(null);
    }

    CommandUpdateEvent takePendingCommand() {
        return pendingCommand.getAndSet(null);
    }

    EdgeHealthView takePendingEdge() {
        return pendingEdge.getAndSet(null);
    }

    boolean takeHeartbeat() {
        return heartbeatRequested.getAndSet(false);
    }

    boolean takeSnapshot() {
        return snapshotRequested.getAndSet(false);
    }

    boolean hasPending() {
        synchronized (batchQueueLock) {
            return pendingTag.get() != null
                    || pendingAlarm.get() != null
                    || pendingCommand.get() != null
                    || pendingEdge.get() != null
                    || !pendingBatchEvents.isEmpty()
                    || !pendingCriticalWriteEvents.isEmpty()
                    || heartbeatRequested.get()
                    || snapshotRequested.get();
        }
    }

    boolean hasPendingBatchEvents() {
        synchronized (batchQueueLock) {
            return !pendingBatchEvents.isEmpty();
        }
    }

    boolean tryLockSend() {
        return sendLock.tryLock();
    }

    void unlockSend() {
        sendLock.unlock();
    }

    boolean markRemoved() {
        return removed.compareAndSet(false, true);
    }

    boolean isRemoved() {
        return removed.get();
    }

    private static String blankToNull(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value;
    }
}
