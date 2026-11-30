package com.factory.central.registry;

import org.springframework.stereotype.Component;

@Component
public class LogbookRetentionGuardNoOp implements LogbookRetentionGuard {

    @Override
    public long readingCount(String siteId, String lineId) {
        return 0L;
    }
}