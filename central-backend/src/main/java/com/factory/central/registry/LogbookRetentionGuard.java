package com.factory.central.registry;

/** M5 replaces the no-op bean with a real logbook_reading counter. */
public interface LogbookRetentionGuard {

    long readingCount(String siteId, String lineId);
}