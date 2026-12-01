package com.factory.central.registry;

import java.util.Optional;
import java.util.UUID;

public interface RegistryScopeLookup {

    Optional<LineScopeInfo> findLine(String siteId, String lineId);

    Optional<TagScopeInfo> findTag(UUID tagId);

    record LineScopeInfo(
            String siteId,
            String lineId,
            String siteName,
            String lineName,
            RegistryLifecycle siteLifecycle,
            RegistryLifecycle lineLifecycle) {}

    record TagScopeInfo(
            UUID id,
            String siteId,
            String lineId,
            String tagCode,
            String unit,
            Double minValue,
            Double maxValue) {}
}