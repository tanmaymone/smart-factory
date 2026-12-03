package com.factory.central.logbook.service;

import com.factory.central.logbook.LogbookEquipmentLookup;
import com.factory.central.logbook.LogbookEquipmentLookup.EquipmentScopeInfo;
import com.factory.central.logbook.persistence.LogbookEquipmentRepository;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class LogbookEquipmentLookupService implements LogbookEquipmentLookup {

    private final LogbookEquipmentRepository equipmentRepository;

    public LogbookEquipmentLookupService(LogbookEquipmentRepository equipmentRepository) {
        this.equipmentRepository = equipmentRepository;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<EquipmentScopeInfo> findById(UUID equipmentId) {
        if (equipmentId == null) {
            return Optional.empty();
        }
        return equipmentRepository.findById(equipmentId).map(this::toInfo);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<EquipmentScopeInfo> findByBusinessId(String siteId, String lineId, String businessId) {
        if (siteId == null || siteId.isBlank() || lineId == null || lineId.isBlank() || businessId == null || businessId.isBlank()) {
            return Optional.empty();
        }
        return equipmentRepository
                .findBySiteIdAndLineIdAndBusinessId(siteId.trim(), lineId.trim(), businessId.trim())
                .map(this::toInfo);
    }

    @Override
    @Transactional(readOnly = true)
    public Map<UUID, EquipmentScopeInfo> findByIds(Collection<UUID> ids) {
        if (ids == null || ids.isEmpty()) {
            return Map.of();
        }
        Map<UUID, EquipmentScopeInfo> out = new HashMap<>();
        for (var row : equipmentRepository.findAllById(ids)) {
            out.put(row.getId(), toInfo(row));
        }
        return Map.copyOf(out);
    }

    private EquipmentScopeInfo toInfo(com.factory.central.logbook.domain.LogbookEquipment row) {
        return new EquipmentScopeInfo(row.getId(), row.getSiteId(), row.getLineId(), row.getBusinessId(), row.isActive());
    }
}