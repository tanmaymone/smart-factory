package com.factory.central.logbook;

import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

public interface LogbookEquipmentLookup {

    Optional<EquipmentScopeInfo> findById(UUID equipmentId);

    Optional<EquipmentScopeInfo> findByBusinessId(String siteId, String lineId, String businessId);

    Map<UUID, EquipmentScopeInfo> findByIds(Collection<UUID> ids);

    record EquipmentScopeInfo(
            UUID id, String siteId, String lineId, String businessId, boolean active) {}
}