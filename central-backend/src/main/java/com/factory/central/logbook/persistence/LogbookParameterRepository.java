package com.factory.central.logbook.persistence;

import com.factory.central.logbook.domain.LogbookParameter;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface LogbookParameterRepository extends JpaRepository<LogbookParameter, UUID> {

    Optional<LogbookParameter> findByEquipmentIdAndName(UUID equipmentId, String name);

    List<LogbookParameter> findByEquipmentIdOrderByNameAsc(UUID equipmentId);

    List<LogbookParameter> findByEquipmentIdAndActiveTrueOrderByNameAsc(UUID equipmentId);

    void deleteByEquipmentId(UUID equipmentId);

    @Query(
            """
            select p.linkedTagId, count(p)
            from LogbookParameter p, LogbookEquipment e
            where p.equipmentId = e.id
              and e.siteId = :siteId
              and e.lineId = :lineId
              and p.linkedTagId is not null
            group by p.linkedTagId
            """)
    List<Object[]> countLinkedTagsOnLine(@Param("siteId") String siteId, @Param("lineId") String lineId);
}