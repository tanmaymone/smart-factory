package com.factory.central.logbook.shiftread;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface ShiftLogbookWindowPort {

    List<ShiftLogbookReadingRow> findReadings(
            String siteId, String lineId, Instant from, Instant toExclusive, int maxRows);

    List<ShiftLogbookCorrectionRow> findCorrections(
            String siteId, String lineId, Instant from, Instant toExclusive, int maxRows);

    record ShiftLogbookReadingRow(
            UUID readingId,
            UUID equipmentId,
            String equipmentBusinessId,
            UUID parameterId,
            boolean adhoc,
            String name,
            String unit,
            String valueText,
            Double valueNumeric,
            Double discrepancyDelta,
            String linkedTagCode,
            Instant recordedAt) {}

    record ShiftLogbookCorrectionRow(
            UUID correctionId,
            UUID readingId,
            String action,
            UUID parameterId,
            boolean adhoc,
            String name,
            String unit,
            Instant correctedAt) {}
}