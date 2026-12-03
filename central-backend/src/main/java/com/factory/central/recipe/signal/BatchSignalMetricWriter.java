package com.factory.central.recipe.signal;

import com.factory.central.recipe.RecipeProperties;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.locks.ReentrantLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

@Component
public class BatchSignalMetricWriter {

    private static final Logger log = LoggerFactory.getLogger(BatchSignalMetricWriter.class);

    private final BatchSignalMetricsJdbcRepository repository;
    private final RecipeProperties properties;
    private final ArrayBlockingQueue<BatchSignalMetricRow> queue;
    private final ReentrantLock flushLock = new ReentrantLock();
    private List<BatchSignalMetricRow> inFlight;
    private boolean inFlightRetried;

    public BatchSignalMetricWriter(BatchSignalMetricsJdbcRepository repository, RecipeProperties properties) {
        this.repository = repository;
        this.properties = properties;
        this.queue = new ArrayBlockingQueue<>(properties.getSignal().getPersistQueueCapacity());
    }

    public boolean enqueue(BatchSignalMetricRow row) {
        if (row == null) {
            return true;
        }
        boolean offered = queue.offer(row);
        if (!offered) {
            log.warn(
                    "Dropping batch_signal_metrics row batch={} tag={} reason=buffer_full",
                    row.batchRunId(),
                    row.tagCode());
        }
        return offered;
    }

    public void scheduledFlush() {
        if (!flushLock.tryLock()) {
            return;
        }
        try {
            flushUnlocked();
        } finally {
            flushLock.unlock();
        }
    }

    public void flushNow() {
        flushLock.lock();
        try {
            while (flushUnlocked() || !queue.isEmpty()) {
                // drain
            }
        } finally {
            flushLock.unlock();
        }
    }

    private boolean flushUnlocked() {
        List<BatchSignalMetricRow> batch;
        if (inFlight != null) {
            batch = inFlight;
        } else {
            int cap = properties.getSignal().getPersistBatchSize();
            batch = new ArrayList<>(Math.min(cap, queue.size()));
            queue.drainTo(batch, cap);
            if (batch.isEmpty()) {
                return false;
            }
            inFlight = batch;
            inFlightRetried = false;
        }
        try {
            repository.batchInsert(batch);
            inFlight = null;
            inFlightRetried = false;
            return true;
        } catch (RuntimeException ex) {
            if (inFlightRetried) {
                log.warn("Dropping batch_signal_metrics batch count={} reason=write_failed", batch.size(), ex);
                inFlight = null;
                inFlightRetried = false;
                return true;
            }
            inFlightRetried = true;
            log.warn("batch_signal_metrics write failed; retry once count={}", batch.size(), ex);
            return true;
        }
    }
}