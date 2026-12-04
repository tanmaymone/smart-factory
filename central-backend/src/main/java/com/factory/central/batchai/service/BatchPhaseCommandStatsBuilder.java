package com.factory.central.batchai.service;

import com.factory.central.batchai.web.dto.BatchPhaseSummaryDtos.PhaseCommandStatsDto;
import com.factory.central.batchai.web.dto.BatchPhaseSummaryDtos.TagCommandInterventionDto;
import com.factory.central.command.read.BatchCommandInterventionPort.CommandInterventionRow;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

final class BatchPhaseCommandStatsBuilder {

    private BatchPhaseCommandStatsBuilder() {}

    static PhaseCommandStatsDto aggregate(List<CommandInterventionRow> rows) {
        Map<String, MutableTag> byTag = new HashMap<>();
        int totalInterventions = 0;
        int totalDispatched = 0;
        int totalRejected = 0;
        for (CommandInterventionRow row : rows) {
            String status = normalize(row.status());
            MutableTag tag = byTag.computeIfAbsent(row.tagCode(), MutableTag::new);
            String origin = row.originType() == null ? "UNKNOWN" : row.originType();
            tag.byOrigin.merge(origin, 1, Integer::sum);
            if ("ACKED".equals(status)) {
                totalInterventions++;
                tag.interventionCount++;
                tag.dispatchedCount++;
                applyDelta(tag, row);
            } else if ("VALIDATED_DISPATCHED".equals(status) || "FAILED_EDGE".equals(status) || "TIMEOUT".equals(status)) {
                tag.dispatchedCount++;
                if ("FAILED_EDGE".equals(status) || "TIMEOUT".equals(status)) {
                    tag.failedCount++;
                }
            } else if ("REJECTED_VALIDATION".equals(status) || "REJECTED_INTERLOCK".equals(status)) {
                totalRejected++;
                tag.rejectedCount++;
            }
        }
        for (MutableTag tag : byTag.values()) {
            totalDispatched += tag.dispatchedCount;
        }
        Map<String, TagCommandInterventionDto> dtoByTag = new HashMap<>();
        byTag.forEach((code, t) -> dtoByTag.put(code, t.toDto()));
        return new PhaseCommandStatsDto(totalInterventions, totalDispatched, totalRejected, Map.copyOf(dtoByTag));
    }

    private static void applyDelta(MutableTag tag, CommandInterventionRow row) {
        Double applied = parseFinite(row.appliedValue());
        if (applied == null) {
            applied = parseFinite(row.requestedValue());
        }
        if (applied == null) {
            return;
        }
        Double prev = parseFinite(row.previousValue());
        if (prev == null) {
            prev = tag.lastApplied;
        }
        if (tag.firstApplied == null) {
            tag.firstApplied = applied;
        }
        tag.lastApplied = applied;
        if (prev != null && Double.isFinite(prev)) {
            double delta = applied - prev;
            tag.netDelta += delta;
            tag.totalAbsDelta += Math.abs(delta);
            tag.deltaSampleCount++;
        }
    }

    static Double parseFinite(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            double v = Double.parseDouble(raw.trim());
            return Double.isFinite(v) ? v : null;
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private static String normalize(String status) {
        return status == null ? "" : status.trim().toUpperCase(Locale.ROOT);
    }

    private static final class MutableTag {
        final String tagCode;
        int interventionCount;
        int dispatchedCount;
        int rejectedCount;
        int failedCount;
        double netDelta;
        double totalAbsDelta;
        int deltaSampleCount;
        Double firstApplied;
        Double lastApplied;
        final Map<String, Integer> byOrigin = new HashMap<>();

        MutableTag(String tagCode) {
            this.tagCode = tagCode;
        }

        TagCommandInterventionDto toDto() {
            return new TagCommandInterventionDto(
                    tagCode,
                    interventionCount,
                    dispatchedCount,
                    rejectedCount,
                    failedCount,
                    deltaSampleCount == 0 ? null : netDelta,
                    deltaSampleCount == 0 ? null : totalAbsDelta,
                    deltaSampleCount,
                    firstApplied,
                    lastApplied,
                    Map.copyOf(byOrigin));
        }
    }
}