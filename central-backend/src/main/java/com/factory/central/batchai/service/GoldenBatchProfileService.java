package com.factory.central.batchai.service;

import com.factory.central.batchai.BatchAiIdGenerator;
import com.factory.central.batchai.BatchAiProperties;
import com.factory.central.batchai.domain.BatchAiErrorCode;
import com.factory.central.batchai.domain.BatchAiErrorResponse;
import com.factory.central.batchai.domain.BatchAiException;
import com.factory.central.batchai.domain.PhaseSummaryStatus;
import com.factory.central.batchai.math.QuantileBandCalculator;
import com.factory.central.batchai.persistence.BatchPhaseSummaryJdbcRepository;
import com.factory.central.batchai.persistence.BatchPhaseSummaryRow;
import com.factory.central.batchai.persistence.GoldenBatchProfileJdbcRepository;
import com.factory.central.batchai.persistence.GoldenBatchProfileRow;
import com.factory.central.batchai.web.dto.BatchPhaseSummaryDtos.PhaseCommandStatsDto;
import com.factory.central.batchai.web.dto.BatchPhaseSummaryDtos.TagPhaseTelemetryStatsDto;
import com.factory.central.batchai.web.dto.GoldenBatchProfileDtos.CreateGoldenBatchProfileRequest;
import com.factory.central.batchai.web.dto.GoldenBatchProfileDtos.GoldenBatchProfileResponse;
import com.factory.central.batchai.web.dto.GoldenBatchProfileDtos.GoldenEnvelopesDto;
import com.factory.central.batchai.web.dto.GoldenBatchProfileDtos.PhaseEnvelopeDto;
import com.factory.central.batchai.web.dto.GoldenBatchProfileDtos.QuantileBandDto;
import com.factory.central.batchai.web.dto.GoldenBatchProfileDtos.TagEnvelopeDto;
import com.factory.central.recipe.BatchProfileReadPort;
import com.factory.central.recipe.BatchRunProfileView;
import com.factory.central.recipe.RecipePhaseProfileView;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class GoldenBatchProfileService {

    private final BatchProfileReadPort batchProfileReadPort;
    private final BatchPhaseSummaryJdbcRepository summaryRepository;
    private final GoldenBatchProfileJdbcRepository profileRepository;
    private final BatchPhaseSummaryJsonMapper summaryJsonMapper;
    private final GoldenProfileJsonMapper envelopeJsonMapper;
    private final BatchAiIdGenerator idGenerator;
    private final BatchAiProperties properties;
    private final Clock clock;

    public GoldenBatchProfileService(
            BatchProfileReadPort batchProfileReadPort,
            BatchPhaseSummaryJdbcRepository summaryRepository,
            GoldenBatchProfileJdbcRepository profileRepository,
            BatchPhaseSummaryJsonMapper summaryJsonMapper,
            GoldenProfileJsonMapper envelopeJsonMapper,
            BatchAiIdGenerator idGenerator,
            BatchAiProperties properties,
            Clock clock) {
        this.batchProfileReadPort = batchProfileReadPort;
        this.summaryRepository = summaryRepository;
        this.profileRepository = profileRepository;
        this.summaryJsonMapper = summaryJsonMapper;
        this.envelopeJsonMapper = envelopeJsonMapper;
        this.idGenerator = idGenerator;
        this.properties = properties;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<GoldenBatchProfileResponse> list(UUID recipeVersionId, boolean activeOnly) {
        requireRecipeVersion(recipeVersionId);
        return profileRepository.listByRecipeVersion(recipeVersionId, activeOnly).stream()
                .map(this::toResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public GoldenBatchProfileResponse get(UUID profileId) {
        return profileRepository
                .findById(profileId)
                .map(this::toResponse)
                .orElseThrow(() -> new BatchAiException(
                        BatchAiErrorCode.GOLDEN_PROFILE_NOT_FOUND, "Golden profile not found", HttpStatus.NOT_FOUND));
    }

    @Transactional
    public GoldenBatchProfileResponse create(CreateGoldenBatchProfileRequest request, String actorId) {
        requireRecipeVersion(request.recipeVersionId());
        validateSourceBatches(request.recipeVersionId(), request.sourceBatchIds());
        boolean activate = request.activate() == null || request.activate();
        GoldenEnvelopesDto envelopes = buildEnvelopes(request.recipeVersionId(), request.sourceBatchIds());
        Instant now = clock.instant();
        UUID id = idGenerator.newId();
        GoldenBatchProfileRow row = new GoldenBatchProfileRow(
                id,
                request.recipeVersionId(),
                request.name().trim(),
                request.notes(),
                List.copyOf(request.sourceBatchIds()),
                envelopeJsonMapper.write(envelopes),
                actorId,
                now,
                activate,
                actorId,
                now);
        batchProfileReadPort.lockRecipeVersionForUpdate(request.recipeVersionId());
        if (activate) {
            profileRepository.deactivateAllActive(request.recipeVersionId());
        }
        try {
            profileRepository.insert(row);
        } catch (DataIntegrityViolationException ex) {
            throw mapInsertConflict(ex);
        }
        return get(id);
    }

    @Transactional
    public GoldenBatchProfileResponse activate(UUID profileId, String actorId) {
        GoldenBatchProfileRow profile = requireProfile(profileId);
        batchProfileReadPort.lockRecipeVersionForUpdate(profile.recipeVersionId());
        profileRepository.deactivateAllActive(profile.recipeVersionId());
        profileRepository.updateActiveAndMeta(profileId, true, actorId, clock.instant());
        return get(profileId);
    }

    @Transactional
    public GoldenBatchProfileResponse deactivate(UUID profileId, String actorId) {
        GoldenBatchProfileRow profile = requireProfile(profileId);
        batchProfileReadPort.lockRecipeVersionForUpdate(profile.recipeVersionId());
        profileRepository.updateActiveAndMeta(profileId, false, actorId, clock.instant());
        return get(profileId);
    }

    private GoldenEnvelopesDto buildEnvelopes(UUID recipeVersionId, List<UUID> sourceBatchIds) {
        List<BatchPhaseSummaryRow> summaries = summaryRepository.listFinalizedByBatchIds(sourceBatchIds);
        Map<UUID, RecipePhaseProfileView> phaseMeta = new HashMap<>();
        for (RecipePhaseProfileView phase : batchProfileReadPort.listPhases(recipeVersionId)) {
            phaseMeta.put(phase.id(), phase);
        }
        Map<UUID, PhaseEnvelopeBuilder> builders = new LinkedHashMap<>();
        for (BatchPhaseSummaryRow summary : summaries) {
            PhaseEnvelopeBuilder builder = builders.computeIfAbsent(summary.phaseId(), PhaseEnvelopeBuilder::new);
            builder.ingest(summary, summaryJsonMapper);
        }
        List<PhaseEnvelopeDto> phases = new ArrayList<>();
        for (RecipePhaseProfileView phase : batchProfileReadPort.listPhases(recipeVersionId)) {
            PhaseEnvelopeBuilder builder = builders.get(phase.id());
            if (builder != null) {
                phases.add(builder.build(phase));
            }
        }
        return new GoldenEnvelopesDto(1, sourceBatchIds.size(), phases);
    }

    private void validateSourceBatches(UUID recipeVersionId, List<UUID> sourceBatchIds) {
        int max = properties.getGolden().getMaxSourceBatches();
        if (sourceBatchIds.size() > max) {
            throw new BatchAiException(
                    BatchAiErrorCode.GOLDEN_SOURCE_BATCH_LIMIT_EXCEEDED,
                    "Too many source batches (max " + max + ")",
                    HttpStatus.UNPROCESSABLE_ENTITY);
        }
        Set<UUID> seen = new HashSet<>();
        List<BatchAiErrorResponse.FieldErrorDetail> errors = new ArrayList<>();
        for (int i = 0; i < sourceBatchIds.size(); i++) {
            UUID batchId = sourceBatchIds.get(i);
            if (!seen.add(batchId)) {
                errors.add(new BatchAiErrorResponse.FieldErrorDetail("sourceBatchIds[" + i + "]", "duplicate batch id"));
                continue;
            }
            BatchRunProfileView batch = batchProfileReadPort
                    .findBatchRun(batchId)
                    .orElse(null);
            if (batch == null) {
                errors.add(new BatchAiErrorResponse.FieldErrorDetail("sourceBatchIds[" + i + "]", "batch not found"));
                continue;
            }
            BatchRunProfileView resolved = batch;
            if (!recipeVersionId.equals(resolved.recipeVersionId())) {
                errors.add(new BatchAiErrorResponse.FieldErrorDetail(
                        "sourceBatchIds[" + i + "]", "batch belongs to different recipe version"));
            } else if (!"COMPLETED".equals(batch.status())) {
                errors.add(new BatchAiErrorResponse.FieldErrorDetail(
                        "sourceBatchIds[" + i + "]", "batch status must be COMPLETED"));
            }
            if (summaryRepository.hasInProgressForBatch(batchId)) {
                errors.add(new BatchAiErrorResponse.FieldErrorDetail(
                        "sourceBatchIds[" + i + "]", "batch has IN_PROGRESS phase summaries"));
            }
            Set<UUID> visited =
                    batchProfileReadPort.findVisitedPhaseIdsByBatchIds(List.of(batchId)).getOrDefault(batchId, Set.of());
            Set<UUID> finalized = new HashSet<>(summaryRepository.findFinalizedPhaseIds(batchId));
            for (UUID phaseId : visited) {
                if (!finalized.contains(phaseId)) {
                    errors.add(new BatchAiErrorResponse.FieldErrorDetail(
                            "sourceBatchIds[" + i + "]", "missing FINALIZED summary for phase " + phaseId));
                }
            }
        }
        if (!errors.isEmpty()) {
            throw new BatchAiException(
                    BatchAiErrorCode.GOLDEN_SOURCE_BATCH_INVALID,
                    "Invalid golden source batches",
                    HttpStatus.UNPROCESSABLE_ENTITY,
                    errors);
        }
    }

    private void requireRecipeVersion(UUID recipeVersionId) {
        batchProfileReadPort
                .findRecipeVersion(recipeVersionId)
                .orElseThrow(() -> new BatchAiException(
                        BatchAiErrorCode.RECIPE_VERSION_NOT_FOUND, "Recipe version not found", HttpStatus.NOT_FOUND));
    }

    private GoldenBatchProfileRow requireProfile(UUID profileId) {
        return profileRepository
                .findById(profileId)
                .orElseThrow(() -> new BatchAiException(
                        BatchAiErrorCode.GOLDEN_PROFILE_NOT_FOUND, "Golden profile not found", HttpStatus.NOT_FOUND));
    }

    private GoldenBatchProfileResponse toResponse(GoldenBatchProfileRow row) {
        return new GoldenBatchProfileResponse(
                row.id(),
                row.recipeVersionId(),
                row.name(),
                row.notes(),
                row.sourceBatchIds(),
                envelopeJsonMapper.read(row.envelopesJson()),
                row.approvedBy(),
                row.approvedAt(),
                row.active(),
                row.updatedBy(),
                row.updatedAt());
    }

    private BatchAiException mapInsertConflict(DataIntegrityViolationException ex) {
        String message = ex.getMostSpecificCause().getMessage();
        String lower = message == null ? "" : message.toLowerCase();
        if (lower.contains("uq_golden_profile_version_name")) {
            return new BatchAiException(
                    BatchAiErrorCode.GOLDEN_PROFILE_NAME_EXISTS,
                    "Golden profile name already exists",
                    HttpStatus.CONFLICT);
        }
        if (lower.contains("uq_golden_profile_active_per_version")) {
            return new BatchAiException(
                    BatchAiErrorCode.GOLDEN_PROFILE_ACTIVE_CONFLICT,
                    "Active golden profile already exists",
                    HttpStatus.CONFLICT);
        }
        throw ex;
    }

    private static final class PhaseEnvelopeBuilder {
        private final UUID phaseId;
        private final List<Double> durations = new ArrayList<>();
        private final List<Double> commandTotals = new ArrayList<>();
        private final Map<String, TagEnvelopeBuilder> tags = new HashMap<>();

        PhaseEnvelopeBuilder(UUID phaseId) {
            this.phaseId = phaseId;
        }

        void ingest(BatchPhaseSummaryRow summary, BatchPhaseSummaryJsonMapper mapper) {
            if (summary.extractionStatus() != PhaseSummaryStatus.FINALIZED) {
                return;
            }
            durations.add(summary.durationSec());
            PhaseCommandStatsDto commands = mapper.readCommands(summary.commandStatsJson());
            commandTotals.add((double) commands.totalInterventions());
            Map<String, TagPhaseTelemetryStatsDto> telemetry = mapper.readTelemetry(summary.telemetryStatsJson());
            for (TagPhaseTelemetryStatsDto stat : telemetry.values()) {
                tags.computeIfAbsent(stat.tagCode(), TagEnvelopeBuilder::new).ingest(stat, commands);
            }
        }

        PhaseEnvelopeDto build(RecipePhaseProfileView phase) {
            Map<String, TagEnvelopeDto> tagDto = new HashMap<>();
            tags.forEach((code, builder) -> tagDto.put(code, builder.build()));
            return new PhaseEnvelopeDto(
                    phaseId,
                    phase.phaseCode(),
                    phase.sequenceOrder(),
                    QuantileBandCalculator.compute(durations),
                    QuantileBandCalculator.compute(commandTotals),
                    Map.copyOf(tagDto));
        }
    }

    private static final class TagEnvelopeBuilder {
        private final String tagCode;
        private String unit;
        private final List<Double> values = new ArrayList<>();
        private final List<Double> mins = new ArrayList<>();
        private final List<Double> maxs = new ArrayList<>();
        private final List<Double> d1s = new ArrayList<>();
        private final List<Double> d2s = new ArrayList<>();
        private final List<Double> peakD1 = new ArrayList<>();
        private final List<Double> peakD2 = new ArrayList<>();
        private final List<Double> ratios = new ArrayList<>();
        private final List<Double> overshoots = new ArrayList<>();
        private final List<Double> commandCounts = new ArrayList<>();

        TagEnvelopeBuilder(String tagCode) {
            this.tagCode = tagCode;
        }

        void ingest(TagPhaseTelemetryStatsDto stat, PhaseCommandStatsDto commands) {
            if (unit == null) {
                unit = stat.unit();
            }
            add(values, stat.mean());
            add(mins, stat.min());
            add(maxs, stat.max());
            add(d1s, stat.meanD1());
            add(d2s, stat.meanD2());
            add(peakD1, stat.peakAbsD1());
            add(peakD2, stat.peakAbsD2());
            add(ratios, stat.timeAtTargetRatio());
            add(overshoots, stat.overshoot());
            var perTag = commands.byTag().get(tagCode);
            add(commandCounts, perTag == null ? 0.0 : (double) perTag.interventionCount());
        }

        TagEnvelopeDto build() {
            return new TagEnvelopeDto(
                    tagCode,
                    unit,
                    QuantileBandCalculator.compute(values),
                    QuantileBandCalculator.compute(mins),
                    QuantileBandCalculator.compute(maxs),
                    QuantileBandCalculator.compute(d1s),
                    QuantileBandCalculator.compute(d2s),
                    QuantileBandCalculator.compute(peakD1),
                    QuantileBandCalculator.compute(peakD2),
                    QuantileBandCalculator.compute(ratios),
                    QuantileBandCalculator.compute(overshoots),
                    QuantileBandCalculator.compute(commandCounts));
        }

        private static void add(List<Double> list, Double value) {
            if (value != null && Double.isFinite(value)) {
                list.add(value);
            }
        }
    }
}