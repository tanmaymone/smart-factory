package com.factory.central.registry;

import java.util.List;
import org.springframework.lang.Nullable;

public interface HmiScopeCleanup {

    long screenCount(String siteId, @Nullable String lineId);

    List<String> purgeDbAndCollectObjectKeys(String siteId, @Nullable String lineId);

    void deletePurgedObjectsQuietly(List<String> objectKeys);
}