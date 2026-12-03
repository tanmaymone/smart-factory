package com.factory.central.recipe.service;

import com.factory.central.recipe.persistence.BatchRunJdbcRepository;
import com.factory.central.registry.BatchRunRetentionGuard;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Service;

@Service
public class RecipeBatchRunRetentionGuard implements BatchRunRetentionGuard {

    private final BatchRunJdbcRepository batchRepository;

    public RecipeBatchRunRetentionGuard(BatchRunJdbcRepository batchRepository) {
        this.batchRepository = batchRepository;
    }

    @Override
    public long batchRunCount(String siteId, @Nullable String lineId) {
        return batchRepository.countByScope(siteId, lineId);
    }
}