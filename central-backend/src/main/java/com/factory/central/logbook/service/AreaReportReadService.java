package com.factory.central.logbook.service;

import com.factory.central.logbook.persistence.AreaReportReadJdbcRepository;
import com.factory.central.logbook.read.AreaReportReadPort;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AreaReportReadService implements AreaReportReadPort {

    private final AreaReportReadJdbcRepository repository;

    public AreaReportReadService(AreaReportReadJdbcRepository repository) {
        this.repository = repository;
    }

    @Override
    @Transactional(readOnly = true)
    public List<LinkedTagRef> linkedTags(String siteId, String lineId) {
        return repository.linkedTags(siteId, lineId);
    }

    @Override
    @Transactional(readOnly = true)
    public List<CatalogParamRef> activeCatalogParams(String siteId, String lineId) {
        return repository.activeCatalogParams(siteId, lineId);
    }

    @Override
    @Transactional(readOnly = true)
    public int countManualRows(String siteId, String lineId, Instant from, Instant to, int limit) {
        return repository.countManualRows(siteId, lineId, from, to, limit);
    }

    @Override
    @Transactional(readOnly = true)
    public ManualReadingPage readManualPage(
            String siteId,
            String lineId,
            Instant from,
            Instant to,
            Instant cursorRecordedAt,
            UUID cursorId,
            int pageSize) {
        List<ManualReadingRow> rows =
                repository.readManualPage(siteId, lineId, from, to, cursorRecordedAt, cursorId, pageSize);
        boolean hasMore = rows.size() == pageSize;
        Instant nextCursorRecordedAt = null;
        UUID nextCursorId = null;
        if (hasMore && !rows.isEmpty()) {
            ManualReadingRow last = rows.getLast();
            nextCursorRecordedAt = last.recordedAt();
            nextCursorId = last.id();
        }
        return new ManualReadingPage(rows, hasMore, nextCursorRecordedAt, nextCursorId);
    }
}