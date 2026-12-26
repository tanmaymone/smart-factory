package com.factory.central.shiftreport;

import com.factory.central.registry.ShiftReportScopeCleanup;
import com.factory.central.shiftreport.persistence.ShiftReportJdbcRepository;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class ShiftReportRegistryScopeCleanup implements ShiftReportScopeCleanup {

    private final ShiftReportJdbcRepository repository;

    public ShiftReportRegistryScopeCleanup(ShiftReportJdbcRepository repository) {
        this.repository = repository;
    }

    @Override
    @Transactional(readOnly = true)
    public long scheduleCount(String siteId, @Nullable String lineId) {
        return repository.scheduleCount(siteId, lineId);
    }

    @Override
    @Transactional
    public void purgeSchedules(String siteId, @Nullable String lineId) {
        repository.purgeSchedules(siteId, lineId);
    }
}