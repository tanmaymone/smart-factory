package com.factory.central.logbook.service;

import com.factory.central.logbook.persistence.LogbookReadingRepository;
import com.factory.central.registry.LogbookRetentionGuard;
import org.springframework.stereotype.Component;

@Component
public class LogbookReadingRetentionGuard implements LogbookRetentionGuard {

    private final LogbookReadingRepository readingRepository;

    public LogbookReadingRetentionGuard(LogbookReadingRepository readingRepository) {
        this.readingRepository = readingRepository;
    }

    @Override
    public long readingCount(String siteId, String lineId) {
        if (lineId == null || lineId.isBlank()) {
            return readingRepository.countBySiteId(siteId);
        }
        return readingRepository.countBySiteIdAndLineId(siteId, lineId);
    }
}