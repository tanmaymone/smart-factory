package com.factory.central.logbook.persistence;

import com.factory.central.logbook.domain.LogbookEquipment;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface LogbookEquipmentRepository extends JpaRepository<LogbookEquipment, UUID> {

    Optional<LogbookEquipment> findByQrToken(UUID qrToken);

    Optional<LogbookEquipment> findBySiteIdAndLineIdAndBusinessId(
            String siteId, String lineId, String businessId);

    @Query(
            """
            SELECT e FROM LogbookEquipment e
            WHERE e.siteId = :siteId
              AND (:lineId IS NULL OR e.lineId = :lineId)
              AND (:activeOnly = false OR e.active = true)
            ORDER BY e.businessId
            """)
    List<LogbookEquipment> findScoped(
            @Param("siteId") String siteId,
            @Param("lineId") String lineId,
            @Param("activeOnly") boolean activeOnly);
}