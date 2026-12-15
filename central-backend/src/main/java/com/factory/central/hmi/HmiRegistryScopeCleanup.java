package com.factory.central.hmi;

import com.factory.central.hmi.persistence.HmiJdbcRepository;
import com.factory.central.hmi.storage.HmiObjectStorage;
import com.factory.central.registry.HmiScopeCleanup;
import java.util.List;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class HmiRegistryScopeCleanup implements HmiScopeCleanup {

    private final HmiJdbcRepository repository;
    private final HmiObjectStorage objectStorage;

    public HmiRegistryScopeCleanup(HmiJdbcRepository repository, HmiObjectStorage objectStorage) {
        this.repository = repository;
        this.objectStorage = objectStorage;
    }

    @Override
  @Transactional(readOnly = true)
    public long screenCount(String siteId, @Nullable String lineId) {
        return repository.countScreens(siteId, lineId);
    }

    @Override
    @Transactional
    public List<String> purgeDbAndCollectObjectKeys(String siteId, @Nullable String lineId) {
        List<String> keys = repository.collectBackgroundKeys(siteId, lineId);
        repository.enableScopeDelete();
        repository.deleteVersionsForScope(siteId, lineId);
        repository.deleteScreensForScope(siteId, lineId);
        return keys;
    }

    @Override
    public void deletePurgedObjectsQuietly(List<String> objectKeys) {
        if (objectKeys == null) {
            return;
        }
        for (String key : objectKeys) {
            objectStorage.deleteQuietly(key);
        }
    }
}