package com.factory.central.logbook.read;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface AreaReportReadPort {

    List<LinkedTagRef> linkedTags(String siteId, String lineId);

    List<CatalogParamRef> activeCatalogParams(String siteId, String lineId);

    int countManualRows(String siteId, String lineId, Instant from, Instant to, int limit);

    ManualReadingPage readManualPage(
            String siteId,
            String lineId,
            Instant from,
            Instant to,
            Instant cursorRecordedAt,
            UUID cursorId,
            int pageSize);

    record LinkedTagRef(UUID tagId, String tagCode, String lifecycle, String dataType, String unit) {}

    record CatalogParamRef(UUID parameterId, String name, String unit, UUID equipmentId, String equipmentBusinessId) {}

    record ManualReadingRow(
            UUID id,
            UUID parameterId,
            String parameterName,
            String parameterUnit,
            String adhocName,
            String adhocUnit,
            String valueText,
            Double valueNumeric,
            Instant recordedAt,
            String recordedBy,
            String equipmentBusinessId) {}

    record ManualReadingPage(List<ManualReadingRow> rows, boolean hasMore, Instant nextCursorRecordedAt, UUID nextCursorId) {}
}