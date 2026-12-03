package com.factory.central.registry;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Narrow read-only export for ACTIVE tag resolution (M3.1 liveness gate). */
public interface ActiveTagLookup {

    List<ActiveTagInfo> listActiveTags(String siteId, String lineId);

    Optional<ActiveTagInfo> findActiveTag(UUID tagId);

    Map<UUID, ActiveTagInfo> findActiveTagsByIds(Collection<UUID> tagIds);

    record ActiveTagInfo(
            UUID id,
            String siteId,
            String lineId,
            String tagCode,
            String description,
            String dataType,
            String unit,
            Double minValue,
            Double maxValue,
            boolean writable) {}
}