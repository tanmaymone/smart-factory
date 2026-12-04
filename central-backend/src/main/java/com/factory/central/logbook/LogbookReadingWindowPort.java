package com.factory.central.logbook;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface LogbookReadingWindowPort {

    List<LogbookReadingSnapshotRow> findInWindow(String siteId, String lineId, Instant from, Instant toInclusive, int maxRows);

    record LogbookReadingSnapshotRow(
            UUID readingId,
            UUID equipmentId,
            String equipmentBusinessId,
            UUID parameterId,
            String parameterName,
            String unit,
            String linkedTagCode,
            String valueText,
            Double valueNumeric,
            Double minValue,
            Double maxValue,
            Instant recordedAt) {}
}