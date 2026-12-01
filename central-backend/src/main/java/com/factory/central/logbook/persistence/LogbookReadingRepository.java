package com.factory.central.logbook.persistence;

import com.factory.central.logbook.domain.LogbookReading;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface LogbookReadingRepository extends JpaRepository<LogbookReading, UUID> {

    boolean existsByEquipmentId(UUID equipmentId);

    boolean existsByParameterId(UUID parameterId);

    long countBySiteId(String siteId);

    long countBySiteIdAndLineId(String siteId, String lineId);

    List<LogbookReading> findByIdempotencyKeyOrderByRecordedAtAsc(String idempotencyKey);
}