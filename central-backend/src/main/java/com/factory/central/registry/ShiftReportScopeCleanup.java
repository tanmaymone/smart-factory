package com.factory.central.registry;

import org.springframework.lang.Nullable;

public interface ShiftReportScopeCleanup {

    long scheduleCount(String siteId, @Nullable String lineId);

    void purgeSchedules(String siteId, @Nullable String lineId);
}