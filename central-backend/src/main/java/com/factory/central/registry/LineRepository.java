package com.factory.central.registry;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface LineRepository extends JpaRepository<Line, LineId> {

    long countBySiteId(String siteId);

    List<Line> findBySiteId(String siteId);
}

