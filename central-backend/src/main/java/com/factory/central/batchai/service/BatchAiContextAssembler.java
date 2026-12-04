package com.factory.central.batchai.service;

import com.factory.central.batchai.BatchAiProperties;
import com.factory.central.batchai.domain.BatchAiErrorCode;
import com.factory.central.batchai.domain.BatchAiException;
import com.factory.central.batchai.domain.SuggestionTriggerType;
import com.factory.central.batchai.web.dto.BatchDriftDtos.BatchDriftSnapshotResponse;
import com.factory.central.batchai.web.dto.BatchSuggestionDtos.MissingMetadataItem;
import com.factory.central.cache.EdgeHealthCache;
import com.factory.central.cache.EdgeHealthEvaluator;
import com.factory.central.cache.EdgeHealthView;
import com.factory.central.cache.LatestTagCache;
import com.factory.central.cache.LatestTagState;
import com.factory.central.cache.StalenessProperties;
import com.factory.central.command.read.BatchCommandInterventionPort;
import com.factory.central.logbook.LogbookReadingWindowPort;
import com.factory.central.logbook.LogbookReadingWindowPort.LogbookReadingSnapshotRow;
import com.factory.central.recipe.BatchAiContextReadPort;
import com.factory.central.recipe.BatchAiContextReadPort.BatchAiRunContextView;
import com.factory.central.recipe.BatchAiContextReadPort.LineProcessContextView;
import com.factory.central.recipe.BatchAiContextReadPort.RecipeAiContextView;
import com.factory.central.recipe.BatchAiContextReadPort.RecipePhaseAiContextView;
import com.factory.central.recipe.BatchAiContextReadPort.RecentRuleExecutionView;
import com.factory.central.recipe.BatchAiContextReadPort.TagSemanticsContextView;
import com.factory.central.recipe.BatchLiveSignalView;
import com.factory.central.recipe.BatchProfileReadPort;
import com.factory.central.registry.RegistryLivenessService;
import com.factory.central.registry.RegistryScopeLookup;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class BatchAiContextAssembler {

    private final BatchAiContextReadPort contextReadPort;
    private final BatchProfileReadPort batchProfileReadPort;
    private final RegistryLivenessService livenessService;
    private final RegistryScopeLookup registryScopeLookup;
    private final LatestTagCache latestTagCache;
    private final EdgeHealthCache edgeHealthCache;
    private final StalenessProperties stalenessProperties;
    private final BatchCommandInterventionPort commandInterventionPort;
    private final LogbookReadingWindowPort logbookReadingWindowPort;
    private final BatchDriftSnapshotService driftSnapshotService;
    private final PiiSanitizer piiSanitizer;
    private final BatchAiProperties properties;
    private final Clock clock;

    public BatchAiContextAssembler(
            BatchAiContextReadPort contextReadPort,
            BatchProfileReadPort batchProfileReadPort,
            RegistryLivenessService livenessService,
            RegistryScopeLookup registryScopeLookup,
            LatestTagCache latestTagCache,
            EdgeHealthCache edgeHealthCache,
            StalenessProperties stalenessProperties,
            BatchCommandInterventionPort commandInterventionPort,
            LogbookReadingWindowPort logbookReadingWindowPort,
            BatchDriftSnapshotService driftSnapshotService,
            PiiSanitizer piiSanitizer,
            BatchAiProperties properties,
            Clock clock) {
        this.contextReadPort = contextReadPort;
        this.batchProfileReadPort = batchProfileReadPort;
        this.livenessService = livenessService;
        this.registryScopeLookup = registryScopeLookup;
        this.latestTagCache = latestTagCache;
        this.edgeHealthCache = edgeHealthCache;
        this.stalenessProperties = stalenessProperties;
        this.commandInterventionPort = commandInterventionPort;
        this.logbookReadingWindowPort = logbookReadingWindowPort;
        this.driftSnapshotService = driftSnapshotService;
        this.piiSanitizer = piiSanitizer;
        this.properties = properties;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public AssembledBatchContext assemble(
            UUID batchId, SuggestionTriggerType triggerType, boolean diagnosticOnlyRequest, String operatorPrompt) {
        Instant now = clock.instant().truncatedTo(ChronoUnit.MICROS);
        BatchAiRunContextView batch = contextReadPort
                .findBatchRunContext(batchId)
                .orElseThrow(() -> new BatchAiException(
                        BatchAiErrorCode.BATCH_NOT_FOUND, "Batch not found", HttpStatus.NOT_FOUND));
        if (!"RUNNING".equals(batch.status()) && !"PAUSED".equals(batch.status())) {
            throw new BatchAiException(
                    BatchAiErrorCode.BATCH_NOT_ACTIVE_FOR_AI,
                    "Batch is not active for AI suggestions",
                    HttpStatus.CONFLICT);
        }
        if (!livenessService.isLineLive(batch.siteId(), batch.lineId())) {
            throw new BatchAiException(
                    BatchAiErrorCode.SCOPE_NOT_ACTIVE, "Site or line is not active", HttpStatus.UNPROCESSABLE_ENTITY);
        }
        RecipeAiContextView recipe = contextReadPort
                .findRecipeContext(batch.recipeVersionId())
                .orElseThrow(() -> new BatchAiException(
                        BatchAiErrorCode.RECIPE_VERSION_NOT_FOUND, "Recipe version not found", HttpStatus.NOT_FOUND));
        RecipePhaseAiContextView phase = contextReadPort
                .findPhase(batch.currentPhaseId())
                .orElseThrow(() -> new BatchAiException(
                        BatchAiErrorCode.PHASE_NOT_FOUND, "Current phase not found", HttpStatus.NOT_FOUND));
        List<String> allowedTags = phase.allowedManipulatedTags() == null
                ? List.of()
                : phase.allowedManipulatedTags().stream().map(String::trim).filter(s -> !s.isEmpty()).toList();

        Optional<LineProcessContextView> lineProfile =
                contextReadPort.findLineProcessProfile(batch.siteId(), batch.lineId());
        List<TagSemanticsContextView> semantics =
                contextReadPort.listTagSemantics(batch.siteId(), batch.lineId());
        Map<String, TagSemanticsContextView> semanticsByTag = semantics.stream()
                .collect(Collectors.toMap(s -> s.tagCode().trim().toUpperCase(Locale.ROOT), s -> s, (a, b) -> a));

        List<MissingMetadataItem> missing = new ArrayList<>();
        if (lineProfile.isEmpty()) {
            missing.add(new MissingMetadataItem(
                    "LINE_PROCESS_PROFILE",
                    batch.siteId() + "/" + batch.lineId(),
                    "line_process_profile is missing for line"));
        }
        for (String tagCode : allowedTags) {
            String key = tagCode.toUpperCase(Locale.ROOT);
            TagSemanticsContextView tagSemantics = semanticsByTag.get(key);
            if (tagSemantics == null) {
                missing.add(new MissingMetadataItem(
                        "TAG_PROCESS_SEMANTICS",
                        tagCode,
                        "tag_process_semantics is missing for allowed manipulated tag"));
            } else if (tagSemantics.controlEffects() == null || tagSemantics.controlEffects().isEmpty()) {
                missing.add(new MissingMetadataItem(
                        "TAG_CONTROL_EFFECTS",
                        tagCode,
                        "tag_process_semantics.control_effects is empty for allowed manipulated tag"));
            }
        }

        boolean diagnosticOnly = diagnosticOnlyRequest || !missing.isEmpty();
        if (!missing.isEmpty() && !diagnosticOnlyRequest) {
            throw contextIncomplete(batch, missing);
        }
        List<String> allowedForPrompt = diagnosticOnly ? List.of() : allowedTags;

        Set<String> trackedTags =
                batchProfileReadPort.resolveTrackedTags(batch.siteId(), batch.lineId(), batch.recipeVersionId());
        Map<String, BatchLiveSignalView> signals = batchProfileReadPort.readLiveSignals(batchId);
        EdgeHealthView edge = EdgeHealthEvaluator.evaluateSite(
                edgeHealthCache.get(batch.siteId()).orElse(null), now, stalenessProperties);
        Map<String, Double> liveNumeric = new HashMap<>();
        Map<String, String> units = new HashMap<>();
        Map<String, Object> liveTags = new LinkedHashMap<>();
        for (String tagCode : trackedTags) {
            LatestTagState latest =
                    latestTagCache.get(batch.siteId(), batch.lineId(), tagCode).orElse(null);
            Double numeric = numericValue(latest);
            liveNumeric.put(tagCode, numeric);
            units.put(
                    tagCode,
                    registryScopeLookup
                            .findLineTagByCode(batch.siteId(), batch.lineId(), tagCode)
                            .map(t -> t.unit())
                            .orElse(null));
            Map<String, Object> tagEntry = new LinkedHashMap<>();
            tagEntry.put("quality", latest == null ? null : latest.quality());
            tagEntry.put("value", numeric);
            tagEntry.put(
                    "freshness",
                    latest == null
                            ? "NO_SAMPLE"
                            : EdgeHealthEvaluator.evaluateTag(latest, edge, now, stalenessProperties));
            BatchLiveSignalView signal = signals.get(tagCode);
            if (signal != null) {
                tagEntry.put("d1", signal.d1());
                tagEntry.put("d2", signal.d2());
                tagEntry.put("r2", signal.r2());
                tagEntry.put("valid", signal.valid());
                tagEntry.put("status", signal.status().name());
                tagEntry.put("resetReason", signal.resetReason());
            }
            liveTags.put(tagCode, tagEntry);
        }

        Optional<BatchDriftSnapshotResponse> drift = driftSnapshotService.findSnapshotIfAvailable(batchId);
        String driftNote = drift.isEmpty() ? "NO_ACTIVE_GOLDEN_PROFILE" : null;

        Instant lookbackStart = now.minus(properties.getSuggestions().getRecentLookbackMinutes(), ChronoUnit.MINUTES);
        var recentCommands = commandInterventionPort.findInWindow(
                batch.siteId(), batch.lineId(), batchId, lookbackStart, now);
        List<LogbookReadingSnapshotRow> recentReadings = logbookReadingWindowPort.findInWindow(
                batch.siteId(),
                batch.lineId(),
                lookbackStart,
                now,
                properties.getSuggestions().getRecentLogbookReadingsLimit());
        List<RecentRuleExecutionView> recentRules = contextReadPort.listRecentRuleExecutions(
                batchId, properties.getSuggestions().getRecentRuleExecutionsLimit());

        Map<String, Object> snapshot = new LinkedHashMap<>();
        lineProfile.ifPresent(p -> snapshot.put("lineProcessProfile", scrubLineProfile(p)));
        snapshot.put("tagProcessSemantics", scrubSemantics(semantics));
        snapshot.put("recipe", recipeView(recipe));
        snapshot.put("phase", phaseView(phase, allowedForPrompt));
        Map<String, Object> batchView = new LinkedHashMap<>();
        batchView.put("batchCode", batch.batchCode());
        batchView.put("status", batch.status());
        batchView.put("currentPhaseId", batch.currentPhaseId());
        batchView.put("startedAt", batch.startedAt());
        batchView.put("autoCommandEnabled", batch.autoCommandEnabled());
        batchView.put("autoCircuitOpen", batch.autoCircuitOpen());
        batchView.put("batchContext", piiSanitizer.scrubMap(batch.batchContext()));
        batchView.put("notes", piiSanitizer.nullableScrub(batch.notes()));
        snapshot.put("batch", batchView);
        snapshot.put("liveTags", liveTags);
        snapshot.put("edge", Map.of("status", edge.status().name(), "stale", edge.stale()));
        snapshot.put("driftSnapshot", drift.orElse(null));
        if (driftNote != null) {
            snapshot.put("driftNote", driftNote);
        }
        if (!missing.isEmpty()) {
            snapshot.put("missingMetadata", missing);
        }
        if (operatorPrompt != null && !operatorPrompt.isBlank()) {
            snapshot.put("operatorPrompt", piiSanitizer.scrubText(operatorPrompt.trim()));
        }
        snapshot.put("recentRuleExecutions", recentRules);
        snapshot.put("recentCommands", recentCommands.stream().limit(properties.getSuggestions().getRecentCommandsLimit()).toList());
        snapshot.put(
                "recentLogbookReadings",
                recentReadings.stream()
                        .map(r -> {
                            Map<String, Object> row = new LinkedHashMap<>();
                            row.put("readingId", r.readingId());
                            row.put("parameterName", r.parameterName());
                            row.put("linkedTagCode", r.linkedTagCode());
                            row.put("valueText", piiSanitizer.nullableScrub(r.valueText()));
                            row.put("valueNumeric", r.valueNumeric());
                            row.put("recordedAt", r.recordedAt());
                            return row;
                        })
                        .toList());

        return new AssembledBatchContext(
                batchId,
                batch.recipeVersionId(),
                batch.currentPhaseId(),
                batch.siteId(),
                batch.lineId(),
                triggerType == null ? SuggestionTriggerType.ON_DEMAND : triggerType,
                diagnosticOnly,
                List.copyOf(allowedForPrompt),
                new LinkedHashMap<>(snapshot),
                new LinkedHashMap<>(liveNumeric),
                new LinkedHashMap<>(units),
                List.copyOf(missing),
                now);
    }

    private BatchAiException contextIncomplete(BatchAiRunContextView batch, List<MissingMetadataItem> missing) {
        List<com.factory.central.batchai.domain.BatchAiErrorResponse.FieldErrorDetail> fieldErrors = missing.stream()
                .map(item -> new com.factory.central.batchai.domain.BatchAiErrorResponse.FieldErrorDetail(
                        fieldName(item), item.message()))
                .toList();
        Map<String, Object> details = Map.of(
                "missingMetadata", missing, "diagnosticOnlySupported", true);
        return new BatchAiException(
                BatchAiErrorCode.CONTEXT_INCOMPLETE,
                "Process context is incomplete for actionable AI suggestions",
                HttpStatus.UNPROCESSABLE_ENTITY,
                fieldErrors,
                details);
    }

    private static String fieldName(MissingMetadataItem item) {
        return switch (item.category()) {
            case "LINE_PROCESS_PROFILE" -> "line_process_profile";
            case "TAG_PROCESS_SEMANTICS" -> "tag_process_semantics." + item.target();
            case "TAG_CONTROL_EFFECTS" -> "tag_process_semantics." + item.target() + ".control_effects";
            default -> item.category().toLowerCase(Locale.ROOT);
        };
    }

    private Map<String, Object> scrubLineProfile(LineProcessContextView profile) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("processType", profile.processType());
        map.put("unitOperations", piiSanitizer.nullableScrub(profile.unitOperations()));
        map.put("utilitiesSummary", piiSanitizer.nullableScrub(profile.utilitiesSummary()));
        map.put("vesselConstraints", piiSanitizer.nullableScrub(profile.vesselConstraints()));
        map.put("safetyNotes", piiSanitizer.nullableScrub(profile.safetyNotes()));
        return map;
    }

    private List<Map<String, Object>> scrubSemantics(List<TagSemanticsContextView> semantics) {
        List<Map<String, Object>> rows = new ArrayList<>();
        for (TagSemanticsContextView s : semantics) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("tagCode", s.tagCode());
            row.put("equipmentLabel", s.equipmentLabel());
            row.put("signalRole", s.signalRole());
            row.put("controlEffects", s.controlEffects());
            row.put("operatingNotes", piiSanitizer.nullableScrub(s.operatingNotes()));
            rows.add(row);
        }
        return rows;
    }

    private static Map<String, Object> recipeView(RecipeAiContextView recipe) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("recipeVersionId", recipe.recipeVersionId());
        map.put("recipeCode", recipe.recipeCode());
        map.put("recipeName", recipe.recipeName());
        map.put("versionNumber", recipe.versionNumber());
        map.put("productFamily", recipe.productFamily());
        map.put("cqa", recipe.cqa() == null ? List.of() : recipe.cqa());
        map.put("failureModes", recipe.failureModes() == null ? List.of() : recipe.failureModes());
        return map;
    }

    private static Map<String, Object> phaseView(RecipePhaseAiContextView phase, List<String> allowedForPrompt) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("phaseId", phase.phaseId());
        map.put("phaseCode", phase.phaseCode());
        map.put("name", phase.name());
        map.put("phaseObjective", phase.phaseObjective());
        map.put("entryCriteria", phase.entryCriteria());
        map.put("exitCriteria", phase.exitCriteria());
        map.put("targetDurationSec", phase.targetDurationSec());
        map.put("maxDurationSec", phase.maxDurationSec());
        map.put("targetSetpoints", phase.targetSetpoints());
        map.put("allowedManipulatedTags", allowedForPrompt);
        return map;
    }

    private static Double numericValue(LatestTagState state) {
        if (state == null) {
            return null;
        }
        Object v = state.value();
        if (v instanceof Number number) {
            double d = number.doubleValue();
            return Double.isFinite(d) ? d : null;
        }
        if (v instanceof String text) {
            try {
                double d = Double.parseDouble(text.trim());
                return Double.isFinite(d) ? d : null;
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        return null;
    }
}