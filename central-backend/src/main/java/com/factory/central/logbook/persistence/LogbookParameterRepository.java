package com.factory.central.logbook.persistence;

import com.factory.central.logbook.domain.LogbookParameter;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface LogbookParameterRepository extends JpaRepository<LogbookParameter, UUID> {

    Optional<LogbookParameter> findByEquipmentIdAndName(UUID equipmentId, String name);

    List<LogbookParameter> findByEquipmentIdOrderByNameAsc(UUID equipmentId);

    List<LogbookParameter> findByEquipmentIdAndActiveTrueOrderByNameAsc(UUID equipmentId);

    void deleteByEquipmentId(UUID equipmentId);
}