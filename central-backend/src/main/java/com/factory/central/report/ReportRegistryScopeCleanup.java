package com.factory.central.report;

import com.factory.central.registry.ReportScopeCleanup;
import com.factory.central.report.persistence.ReportJdbcRepository;
import com.factory.central.report.storage.ReportBrandingStorage;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Component
public class ReportRegistryScopeCleanup implements ReportScopeCleanup {

    private final ReportJdbcRepository repository;
    private final ReportBrandingStorage storage;

    public ReportRegistryScopeCleanup(ReportJdbcRepository repository, ReportBrandingStorage storage) {
        this.repository = repository;
        this.storage = storage;
    }

    @Override
    @Transactional
    public void purgeForSite(String siteId) {
        List<String> logoKeys = new ArrayList<>(repository.collectLogoKeysForSite(siteId));
        repository.enableScopeDelete();
        repository.purgeFormatsForSite(siteId);
        repository.deleteBrandingForSite(siteId);
        scheduleDeleteAfterCommit(logoKeys);
    }

    @Override
    @Transactional
    public void purgeForLine(String siteId, String lineId) {
        repository.enableScopeDelete();
        repository.purgeFormatsForLine(siteId, lineId);
    }

    private void scheduleDeleteAfterCommit(List<String> keys) {
        if (keys.isEmpty()) {
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                for (String key : keys) {
                    storage.deleteQuietly(key);
                }
            }
        });
    }
}