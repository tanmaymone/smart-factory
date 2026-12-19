package com.factory.central.exportgate;

import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import org.springframework.stereotype.Component;

@Component
public class HistoryConcurrencyGate {

    private final Semaphore semaphore;
    private final long acquireTimeoutMs;

    public HistoryConcurrencyGate(HistoryGateProperties properties) {
        this.semaphore = new Semaphore(properties.maxConcurrent(), true);
        this.acquireTimeoutMs = properties.acquireTimeoutMs();
    }

    public ExportPermit acquireOrThrow() {
        boolean acquired;
        try {
            if (acquireTimeoutMs == 0) {
                acquired = semaphore.tryAcquire();
            } else {
                acquired = semaphore.tryAcquire(acquireTimeoutMs, TimeUnit.MILLISECONDS);
            }
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new ExportBusyException();
        }
        if (!acquired) {
            throw new ExportBusyException();
        }
        return new ExportPermit(semaphore);
    }
}