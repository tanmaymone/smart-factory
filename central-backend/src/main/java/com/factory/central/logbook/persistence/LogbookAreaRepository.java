package com.factory.central.logbook.persistence;

import com.factory.central.logbook.domain.LogbookArea;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface LogbookAreaRepository extends JpaRepository<LogbookArea, UUID> {

    Optional<LogbookArea> findBySiteIdAndLineIdAndName(String siteId, String lineId, String name);
}