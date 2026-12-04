package com.factory.central.recipe.service;

import com.factory.central.recipe.PhaseIntervalView;
import com.factory.central.recipe.RecipePhaseProfileView;
import com.factory.central.recipe.domain.BatchPhaseHistoryEntry;
import com.factory.central.recipe.domain.BatchRun;
import com.factory.central.recipe.domain.BatchRunStatus;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

final class BatchPhaseIntervalComputer {

    private BatchPhaseIntervalComputer() {}

    static List<PhaseIntervalView> compute(
            BatchRun batch,
            List<BatchPhaseHistoryEntry> history,
            Map<UUID, RecipePhaseProfileView> phaseById,
            Instant effectiveAsOf) {
        if (history.isEmpty()) {
            return List.of();
        }
        List<BatchPhaseHistoryEntry> ordered =
                history.stream().sorted(Comparator.comparing(BatchPhaseHistoryEntry::transitionedAt)).toList();
        Map<UUID, List<Segment>> segmentsByPhase = new HashMap<>();
        for (int i = 0; i < ordered.size(); i++) {
            BatchPhaseHistoryEntry entry = ordered.get(i);
            UUID phaseId = entry.toPhaseId();
            Instant start = entry.transitionedAt();
            Instant end = i + 1 < ordered.size() ? ordered.get(i + 1).transitionedAt() : terminalEnd(batch, effectiveAsOf);
            end = end.isBefore(start) ? start : end;
            boolean endInclusive = i + 1 >= ordered.size();
            segmentsByPhase.computeIfAbsent(phaseId, k -> new ArrayList<>()).add(new Segment(start, end, endInclusive));
        }
        List<PhaseIntervalView> out = new ArrayList<>();
        boolean batchEnded =
                batch.status() == BatchRunStatus.COMPLETED || batch.status() == BatchRunStatus.ABORTED;
        for (var e : segmentsByPhase.entrySet()) {
            UUID phaseId = e.getKey();
            RecipePhaseProfileView phase = phaseById.get(phaseId);
            if (phase == null) {
                continue;
            }
            Instant start = e.getValue().stream().map(Segment::start).min(Instant::compareTo).orElse(effectiveAsOf);
            Instant end = e.getValue().stream().map(Segment::end).max(Instant::compareTo).orElse(start);
            boolean anyInclusive = e.getValue().stream().anyMatch(Segment::endInclusive);
            boolean finalized = batchEnded || !phaseId.equals(batch.currentPhaseId());
            out.add(new PhaseIntervalView(
                    phaseId, phase.phaseCode(), phase.sequenceOrder(), start, end, anyInclusive, finalized));
        }
        out.sort(Comparator.comparingInt(PhaseIntervalView::sequenceOrder));
        return out;
    }

    private static Instant terminalEnd(BatchRun batch, Instant effectiveAsOf) {
        if (batch.endedAt() != null) {
            return batch.endedAt();
        }
        return effectiveAsOf;
    }

    static Instant effectiveAsOf(Instant now, List<BatchPhaseHistoryEntry> history) {
        Instant last = history.stream()
                .map(BatchPhaseHistoryEntry::transitionedAt)
                .max(Instant::compareTo)
                .orElse(now);
        return now.isAfter(last) ? now : last;
    }

    private record Segment(Instant start, Instant end, boolean endInclusive) {}
}