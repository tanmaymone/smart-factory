package com.factory.central.recipe.service.backtest;

import com.factory.central.recipe.domain.BatchPhaseHistoryEntry;
import com.factory.central.recipe.domain.BatchRun;
import com.factory.central.recipe.domain.RecipePhase;
import com.factory.central.recipe.web.dto.RecipeBacktestDtos.BacktestPhaseAlignmentDto;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

final class BatchPhaseAlignmentResolver {

    record ReplayPhaseSegment(UUID targetPhaseId, String targetPhaseCode, Instant from, Instant to) {}

    private BatchPhaseAlignmentResolver() {}

    static AlignmentResult resolve(
            UUID targetVersionId,
            UUID batchRecipeVersionId,
            BatchRun batch,
            List<BatchPhaseHistoryEntry> history,
            List<RecipePhase> targetPhases,
            List<RecipePhase> batchPhases) {
        Map<UUID, RecipePhase> targetById = new HashMap<>();
        Map<String, RecipePhase> targetByCode = new HashMap<>();
        for (RecipePhase phase : targetPhases) {
            targetById.put(phase.id(), phase);
            if (phase.phaseCode() != null) {
                targetByCode.put(phase.phaseCode().trim().toUpperCase(Locale.ROOT), phase);
            }
        }
        Map<UUID, RecipePhase> batchPhaseById = new HashMap<>();
        for (RecipePhase phase : batchPhases) {
            batchPhaseById.put(phase.id(), phase);
        }
        Instant batchStart = batch.startedAt();
        Instant batchEnd = batch.endedAt();
        if (batchStart == null || batchEnd == null) {
            return new AlignmentResult(List.of(), List.of());
        }
        List<BacktestPhaseAlignmentDto> alignmentRows = new ArrayList<>();
        List<ReplayPhaseSegment> segments = new ArrayList<>();
        if (history == null || history.isEmpty()) {
            MappedPhase mapped = mapPhase(
                    batch.currentPhaseId(), null, targetVersionId, batchRecipeVersionId, targetById, targetByCode, batchPhaseById);
            alignmentRows.add(new BacktestPhaseAlignmentDto(
                    batch.currentPhaseId(),
                    mapped.historicalCode(),
                    mapped.targetPhaseId(),
                    mapped.targetCode(),
                    mapped.strategy(),
                    batchStart,
                    batchEnd));
            if (mapped.targetPhaseId() != null) {
                segments.add(new ReplayPhaseSegment(mapped.targetPhaseId(), mapped.targetCode(), batchStart, batchEnd));
            }
            return new AlignmentResult(List.copyOf(alignmentRows), List.copyOf(segments));
        }
        List<BatchPhaseHistoryEntry> ordered =
                history.stream().sorted(Comparator.comparing(BatchPhaseHistoryEntry::transitionedAt)).toList();
        for (int i = 0; i < ordered.size(); i++) {
            BatchPhaseHistoryEntry entry = ordered.get(i);
            UUID historicalPhaseId = entry.toPhaseId();
            Instant from = entry.transitionedAt();
            Instant to = i + 1 < ordered.size() ? ordered.get(i + 1).transitionedAt() : batchEnd;
            if (to.isBefore(from)) {
                to = from;
            }
            RecipePhase historical = batchPhaseById.get(historicalPhaseId);
            String historicalCode = historical == null ? null : historical.phaseCode();
            MappedPhase mapped = mapPhase(
                    historicalPhaseId,
                    historicalCode,
                    targetVersionId,
                    batchRecipeVersionId,
                    targetById,
                    targetByCode,
                    batchPhaseById);
            alignmentRows.add(new BacktestPhaseAlignmentDto(
                    historicalPhaseId,
                    historicalCode,
                    mapped.targetPhaseId(),
                    mapped.targetCode(),
                    mapped.strategy(),
                    from,
                    to));
            if (mapped.targetPhaseId() != null) {
                segments.add(new ReplayPhaseSegment(mapped.targetPhaseId(), mapped.targetCode(), from, to));
            }
        }
        return new AlignmentResult(List.copyOf(alignmentRows), mergeSegments(segments));
    }

    private static List<ReplayPhaseSegment> mergeSegments(List<ReplayPhaseSegment> segments) {
        if (segments.isEmpty()) {
            return List.of();
        }
        List<ReplayPhaseSegment> merged = new ArrayList<>();
        ReplayPhaseSegment current = segments.getFirst();
        for (int i = 1; i < segments.size(); i++) {
            ReplayPhaseSegment next = segments.get(i);
            if (current.targetPhaseId().equals(next.targetPhaseId())) {
                current = new ReplayPhaseSegment(current.targetPhaseId(), current.targetPhaseCode(), current.from(), next.to());
            } else {
                merged.add(current);
                current = next;
            }
        }
        merged.add(current);
        return List.copyOf(merged);
    }

    private static MappedPhase mapPhase(
            UUID historicalPhaseId,
            String historicalPhaseCode,
            UUID targetVersionId,
            UUID batchRecipeVersionId,
            Map<UUID, RecipePhase> targetById,
            Map<String, RecipePhase> targetByCode,
            Map<UUID, RecipePhase> batchPhaseById) {
        if (historicalPhaseId == null) {
            return new MappedPhase(null, null, null, null, "UNMAPPED");
        }
        if (targetVersionId.equals(batchRecipeVersionId) && targetById.containsKey(historicalPhaseId)) {
            RecipePhase phase = targetById.get(historicalPhaseId);
            return new MappedPhase(historicalPhaseId, phase.phaseCode(), phase.id(), phase.phaseCode(), "MATCH_BY_ID");
        }
        RecipePhase historical = batchPhaseById.get(historicalPhaseId);
        String code = historicalPhaseCode;
        if (code == null && historical != null) {
            code = historical.phaseCode();
        }
        if (code != null) {
            RecipePhase byCode = targetByCode.get(code.trim().toUpperCase(Locale.ROOT));
            if (byCode != null) {
                return new MappedPhase(historicalPhaseId, code, byCode.id(), byCode.phaseCode(), "MATCH_BY_CODE");
            }
        }
        if (historical != null) {
            for (RecipePhase target : targetById.values()) {
                if (target.sequenceOrder() == historical.sequenceOrder()) {
                    return new MappedPhase(
                            historicalPhaseId,
                            code,
                            target.id(),
                            target.phaseCode(),
                            "MATCH_BY_SEQUENCE");
                }
            }
        }
        return new MappedPhase(historicalPhaseId, code, null, null, "UNMAPPED");
    }

    private record MappedPhase(UUID historicalId, String historicalCode, UUID targetPhaseId, String targetCode, String strategy) {}

    public record AlignmentResult(List<BacktestPhaseAlignmentDto> alignment, List<ReplayPhaseSegment> segments) {}
}