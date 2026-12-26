package com.factory.central.exportgate;

import java.util.concurrent.Semaphore;
import java.util.concurrent.atomic.AtomicBoolean;

public final class ExportPermit implements AutoCloseable {

    private final Semaphore semaphore;
    private final AtomicBoolean released = new AtomicBoolean();

    ExportPermit(Semaphore semaphore) {
        this.semaphore = semaphore;
    }

    @Override
    public void close() {
        if (released.compareAndSet(false, true)) {
            semaphore.release();
        }
    }
}