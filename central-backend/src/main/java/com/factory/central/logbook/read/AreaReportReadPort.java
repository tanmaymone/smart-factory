package com.factory.central.logbook.read;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AreaReportReadPort {

    Optional<AreaRef> findArea(String siteId, String lineId, UUID areaId);

    List<AreaSummary> listAreas(String siteId, String lineId);

    List<LinkedTagRef> linkedTags(String siteId, String lineId, UUID areaId);

    List<CatalogParamRef> activeCatalogParams(String siteId, String lineId, UUID areaId);

    int countManualRows(String siteId, String lineId, UUID areaId, Instant from, Instant to, int limit);

    ManualReadingPage readManualPage(
            String siteId,
            String lineId,
            UUID areaId,
            Instant from,
            Instant to,
            Instant cursorRecordedAt,
            UUID cursorId,
            int pageSize);

    record AreaRef(UUID id, String siteId, String lineId, String name) {}

    record AreaSummary(UUID id, String name, int linkedTagCount, int catalogParamCount) {}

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