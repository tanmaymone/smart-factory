package com.factory.central.registry;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface RegistryScopeLookup {

    Optional<LineScopeInfo> findLine(String siteId, String lineId);

    Optional<SiteScopeInfo> findSite(String siteId);

    Optional<TagScopeInfo> findTag(UUID tagId);

    Optional<LineTagInfo> findLineTag(UUID tagId);

    Optional<LineTagInfo> findLineTagByCode(String siteId, String lineId, String tagCode);

    List<LineTagInfo> listLineTags(String siteId, String lineId);

    record SiteScopeInfo(String siteId, String siteName, String timezone, RegistryLifecycle lifecycle) {}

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

    record LineTagInfo(
            UUID id,
            String siteId,
            String lineId,
            String tagCode,
            String description,
            String dataType,
            String unit,
            Double minValue,
            Double maxValue,
            double deadband,
            boolean writable,
            boolean critical,
            RegistryLifecycle lifecycle) {}
}