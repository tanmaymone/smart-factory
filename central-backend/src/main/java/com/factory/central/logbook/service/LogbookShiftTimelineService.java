package com.factory.central.logbook.service;

import com.factory.central.command.CommandAuditReadPort;
import com.factory.central.command.CommandAuditReadPort.CommandAuditTimelineEntry;
import com.factory.central.logbook.persistence.LogbookEvidenceReviewJdbcRepository;
import com.factory.central.logbook.persistence.LogbookShiftTimelineJdbcRepository;
import com.factory.central.logbook.web.dto.LogbookReadingDtos.EvidenceReviewView;
import com.factory.central.logbook.persistence.LogbookShiftTimelineJdbcRepository.LogbookTimelineRow;
import com.factory.central.logbook.web.dto.LogbookMonitorDtos.ValidatedScope;
import com.factory.central.logbook.web.dto.LogbookTimelineDtos.ShiftTimelineItem;
import com.factory.central.logbook.web.dto.LogbookTimelineDtos.ShiftTimelineItem.CommandDetail;
import com.factory.central.logbook.web.dto.LogbookTimelineDtos.ShiftTimelineItem.CorrectionDetail;
import com.factory.central.logbook.web.dto.LogbookTimelineDtos.ShiftTimelineItem.ReadingDetail;
import com.factory.central.logbook.web.dto.LogbookTimelineDtos.ShiftTimelinePageResponse;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;

@Service
public class LogbookShiftTimelineService {

    private static final int COMMAND_RANK = 0;
    private static final int READING_RANK = 1;
    private static final int CORRECTION_RANK = 2;

    private static final Comparator<MergedItem> MERGE_ORDER = Comparator.comparing(
                    MergedItem::occurredAt, Comparator.reverseOrder())
            .thenComparingInt(MergedItem::eventTypeRank)
            .thenComparing(MergedItem::eventId, UnsignedUuidOrder.descending());

    private final LogbookShiftTimelineJdbcRepository logbookRepository;
    private final LogbookEvidenceReviewJdbcRepository evidenceReviewRepository;
    private final CommandAuditReadPort commandAuditReadPort;

    public LogbookShiftTimelineService(
            LogbookShiftTimelineJdbcRepository logbookRepository,
            LogbookEvidenceReviewJdbcRepository evidenceReviewRepository,
            CommandAuditReadPort commandAuditReadPort) {
        this.logbookRepository = logbookRepository;
        this.evidenceReviewRepository = evidenceReviewRepository;
        this.commandAuditReadPort = commandAuditReadPort;
    }

    public ShiftTimelinePageResponse page(ValidatedScope scope, int page, int size) {
        long totalLogbook = logbookRepository.countReadingsAndCorrections(
                scope.siteId(), scope.lineId(), scope.from(), scope.to());
        long totalCommand =
                commandAuditReadPort.countInWindow(scope.siteId(), scope.lineId(), scope.from(), scope.to());
        long totalElements = totalLogbook + totalCommand;
        int totalPages = size <= 0 ? 0 : (int) Math.ceil((double) totalElements / size);

        int needed = (page + 1) * size;
        List<MergedItem> merged = new ArrayList<>();
        merged.addAll(loadCommands(scope, needed));
        merged.addAll(loadLogbook(scope, needed));
        merged.sort(MERGE_ORDER);

        int fromIndex = Math.min(page * size, merged.size());
        int toIndex = Math.min(fromIndex + size, merged.size());
        List<ShiftTimelineItem> items = merged.subList(fromIndex, toIndex).stream()
                .map(MergedItem::toDto)
                .toList();

        return new ShiftTimelinePageResponse(
                scope.siteId(),
                scope.lineId(),
                scope.from(),
                scope.to(),
                page,
                size,
                totalElements,
                totalPages,
                items);
    }

    private List<MergedItem> loadCommands(ValidatedScope scope, int limit) {
        return commandAuditReadPort
                .findInWindow(scope.siteId(), scope.lineId(), scope.from(), scope.to(), limit)
                .stream()
                .map(LogbookShiftTimelineService::fromCommand)
                .toList();
    }

    private List<MergedItem> loadLogbook(ValidatedScope scope, int limit) {
        List<LogbookTimelineRow> rows = logbookRepository.findReadingsAndCorrections(
                scope.siteId(), scope.lineId(), scope.from(), scope.to(), limit);
        Set<UUID> readingIds = new HashSet<>();
        for (LogbookTimelineRow row : rows) {
            if (row.eventTypeRank() == READING_RANK && row.readingId() != null) {
                readingIds.add(row.readingId());
            }
        }
        Map<UUID, EvidenceReviewView> reviews =
                readingIds.isEmpty() ? Map.of() : evidenceReviewRepository.findByReadingIds(readingIds);
        return rows.stream().map(row -> fromLogbookRow(row, reviews)).toList();
    }

    private static MergedItem fromCommand(CommandAuditTimelineEntry e) {
        String summary = "Command " + e.tagCode() + " → " + e.requestedValue() + " (" + e.status() + ")";
        CommandDetail detail = new CommandDetail(
                e.commandId(),
                e.tagCode(),
                e.requestedValue(),
                e.previousValue(),
                e.appliedValue(),
                e.status(),
                e.reason(),
                e.rejectionReason(),
                e.ackedAt());
        return new MergedItem(
                e.commandId(),
                COMMAND_RANK,
                e.createdAt(),
                e.siteId(),
                e.lineId(),
                e.requestedBy(),
                summary,
                "COMMAND_AUDIT",
                detail,
                null,
                null);
    }

    private static MergedItem fromLogbookRow(LogbookTimelineRow row, Map<UUID, EvidenceReviewView> reviews) {
        if (row.eventTypeRank() == READING_RANK) {
            boolean hasEvidence = row.evidenceObjectKey() != null && !row.evidenceObjectKey().isBlank();
            String evidenceUrl = hasEvidence ? "/api/logbook/readings/" + row.readingId() + "/evidence" : null;
            String valueDisplay = row.valueText() != null ? row.valueText() : formatNum(row.valueNumeric());
            String summary = "Round reading " + row.parameterName() + " @ " + row.equipmentBusinessId() + ": "
                    + valueDisplay;
            boolean unregistered = row.parameterId() == null;
            ReadingDetail reading = new ReadingDetail(
                    row.readingId(),
                    row.equipmentId(),
                    row.equipmentBusinessId(),
                    row.areaName(),
                    row.parameterId(),
                    row.parameterName(),
                    row.parameterUnit(),
                    unregistered,
                    row.valueText(),
                    row.valueNumeric(),
                    hasEvidence,
                    evidenceUrl,
                    reviews.get(row.readingId()),
                    row.updatedBy());
            return new MergedItem(
                    row.eventId(),
                    READING_RANK,
                    row.occurredAt(),
                    row.siteId(),
                    row.lineId(),
                    row.actorId(),
                    summary,
                    "ROUND_READING",
                    null,
                    reading,
                    null);
        }
        String summary = "Correction " + row.correctionAction() + " on " + row.parameterName() + " @ "
                + row.equipmentBusinessId();
        boolean unregistered = row.parameterId() == null;
        CorrectionDetail correction = new CorrectionDetail(
                row.correctionId(),
                row.requestId(),
                row.readingId(),
                row.correctionAction(),
                row.equipmentId(),
                row.equipmentBusinessId(),
                row.parameterId(),
                row.parameterName(),
                row.parameterUnit(),
                unregistered,
                row.priorValueText(),
                row.priorValueNumeric(),
                row.newValueText(),
                row.newValueNumeric(),
                row.originalRecordedBy(),
                row.originalRecordedAt(),
                row.requestedBy(),
                row.actorId(),
                row.reason(),
                row.reviewNote());
        return new MergedItem(
                row.eventId(),
                CORRECTION_RANK,
                row.occurredAt(),
                row.siteId(),
                row.lineId(),
                row.actorId(),
                summary,
                "READING_CORRECTION",
                null,
                null,
                correction);
    }

    private static String formatNum(Double n) {
        return n == null ? "—" : String.valueOf(n);
    }

    private record MergedItem(
            UUID eventId,
            int eventTypeRank,
            java.time.Instant occurredAt,
            String siteId,
            String lineId,
            String actorId,
            String summary,
            String eventType,
            CommandDetail command,
            ReadingDetail reading,
            CorrectionDetail correction) {

        ShiftTimelineItem toDto() {
            return new ShiftTimelineItem(
                    eventId, eventType, occurredAt, siteId, lineId, actorId, summary, command, reading, correction);
        }
    }
}