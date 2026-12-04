package com.factory.central.batchai.llm;

import com.factory.central.batchai.BatchAiProperties;
import com.factory.central.batchai.domain.BatchAiErrorCode;
import com.factory.central.batchai.domain.BatchAiException;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

@Component
public class BatchAiRateLimiter {

    private final BatchAiProperties properties;
    private final Clock clock;
    private final ConcurrentHashMap<UUID, Deque<Instant>> windows = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<UUID, Object> locks = new ConcurrentHashMap<>();

    public BatchAiRateLimiter(BatchAiProperties properties, Clock clock) {
        this.properties = properties;
        this.clock = clock;
    }

    public void tryAcquire(UUID batchRunId) {
        Instant now = clock.instant();
        long windowSec = properties.getRateLimit().getWindowSeconds();
        int max = properties.getRateLimit().getMaxRequestsPerBatchWindow();
        evictIfNeeded();
        Object lock = locks.computeIfAbsent(batchRunId, id -> new Object());
        synchronized (lock) {
            Deque<Instant> deque = windows.computeIfAbsent(batchRunId, id -> new ArrayDeque<>());
            Instant cutoff = now.minusSeconds(windowSec);
            while (!deque.isEmpty() && !deque.peekFirst().isAfter(cutoff)) {
                deque.removeFirst();
            }
            if (deque.size() >= max) {
                throw new BatchAiException(
                        BatchAiErrorCode.AI_RATE_LIMITED,
                        "AI suggestion rate limit exceeded for batch",
                        HttpStatus.TOO_MANY_REQUESTS);
            }
            deque.addLast(now);
        }
    }

    private void evictIfNeeded() {
        int cap = properties.getRateLimit().getMaxTrackedBatches();
        if (windows.size() <= cap) {
            return;
        }
        for (Map.Entry<UUID, Deque<Instant>> entry : windows.entrySet()) {
            Deque<Instant> deque = entry.getValue();
            if (deque.isEmpty()) {
                windows.remove(entry.getKey(), deque);
                locks.remove(entry.getKey());
            }
        }
        while (windows.size() > cap) {
            UUID first = windows.keys().hasMoreElements() ? windows.keys().nextElement() : null;
            if (first == null) {
                break;
            }
            windows.remove(first);
            locks.remove(first);
        }
    }
}