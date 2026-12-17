package com.factory.central.logbook.service;

import com.factory.central.access.ActorContext;
import com.factory.central.logbook.LogbookIdGenerator;
import com.factory.central.logbook.LogbookProperties;
import com.factory.central.logbook.domain.LogbookEquipment;
import com.factory.central.logbook.domain.LogbookErrorCode;
import com.factory.central.logbook.domain.LogbookErrorResponse;
import com.factory.central.logbook.domain.LogbookException;
import com.factory.central.logbook.domain.LogbookParameter;
import com.factory.central.logbook.domain.LogbookReading;
import com.factory.central.logbook.persistence.LogbookEquipmentRepository;
import com.factory.central.logbook.persistence.LogbookEvidenceReviewJdbcRepository;
import com.factory.central.logbook.persistence.LogbookParameterRepository;
import com.factory.central.logbook.persistence.LogbookReadingJdbcRepository;
import com.factory.central.logbook.persistence.LogbookReadingRepository;
import com.factory.central.logbook.service.AdhocReadingEntrySupport.PreparedReadingEntry;
import com.factory.central.logbook.service.LogbookReadingMultipartParts.EvidenceUploadPart;
import com.factory.central.logbook.service.LogbookReadingMultipartParts.ParsedMultipart;
import com.factory.central.logbook.service.evidence.LogbookEvidenceReviewWorker;
import com.factory.central.logbook.service.evidence.LogbookEvidenceReviewWorker.ReviewJob;
import com.factory.central.logbook.service.evidence.LogbookEvidenceVisionClient.VisionReadingContext;
import com.factory.central.logbook.web.dto.LogbookReadingDtos.EvidenceReviewView;
import com.factory.central.logbook.web.dto.LogbookReadingDtos.SubmitRoundReadingsRequest;
import com.factory.central.logbook.web.dto.LogbookReadingDtos.SubmitRoundReadingsResponse;
import com.factory.central.registry.RegistryLivenessService;
import java.io.IOException;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class LogbookRoundReadingSubmitService {

    private final LogbookEquipmentRepository equipmentRepository;
    private final LogbookParameterRepository parameterRepository;
    private final LogbookReadingRepository readingRepository;
    private final LogbookReadingJdbcRepository readingJdbcRepository;
    private final LogbookEvidenceReviewJdbcRepository reviewRepository;
    private final RegistryLivenessService livenessService;
    private final ReadingValueParser valueParser;
    private final LogbookEvidenceService evidenceService;
    private final LogbookEvidenceReviewWorker reviewWorker;
    private final LogbookIdGenerator idGenerator;
    private final Clock clock;
    private final TransactionTemplate transactionTemplate;
    private final LogbookProperties properties;

    public LogbookRoundReadingSubmitService(
            LogbookEquipmentRepository equipmentRepository,
            LogbookParameterRepository parameterRepository,
            LogbookReadingRepository readingRepository,
            LogbookReadingJdbcRepository readingJdbcRepository,
            LogbookEvidenceReviewJdbcRepository reviewRepository,
            RegistryLivenessService livenessService,
            ReadingValueParser valueParser,
            LogbookEvidenceService evidenceService,
            LogbookEvidenceReviewWorker reviewWorker,
            LogbookIdGenerator idGenerator,
            Clock clock,
            TransactionTemplate transactionTemplate,
            LogbookProperties properties) {
        this.equipmentRepository = equipmentRepository;
        this.parameterRepository = parameterRepository;
        this.readingRepository = readingRepository;
        this.readingJdbcRepository = readingJdbcRepository;
        this.reviewRepository = reviewRepository;
        this.livenessService = livenessService;
        this.valueParser = valueParser;
        this.evidenceService = evidenceService;
        this.reviewWorker = reviewWorker;
        this.idGenerator = idGenerator;
        this.clock = clock;
        this.transactionTemplate = transactionTemplate;
        this.properties = properties;
    }

    public SubmitRoundReadingsResponse submitMultipart(
            ActorContext actor, SubmitRoundReadingsRequest request, String idempotencyHeader, ParsedMultipart multipart) {
        String actorId = requireActorId(actor);
        String idempotencyKey = resolveIdempotencyKey(request, idempotencyHeader);
        PreflightContext preflight = transactionTemplate.execute(
                status -> runPreflight(actorId, request, idempotencyKey));
        if (preflight.idempotencyCommitted()) {
            return buildResponseFromExisting(idempotencyKey, preflight, actorId, request);
        }
        Set<String> existingIdentities = preflight.existingIdentities();
        long maxFile = properties.getEvidence().getMaxUploadBytes();
        RoundReadingEvidenceSupport.validateEvidenceRefsAfterPreflight(
                request,
                preflight.prepared(),
                existingIdentities,
                multipart.evidenceByRef(),
                maxFile,
                maxFile);
        List<PreparedReadingEntry> newEntries = preflight.prepared().stream()
                .filter(e -> !existingIdentities.contains(e.identityKey()))
                .toList();
        Set<String> refsNeeded = new LinkedHashSet<>();
        for (PreparedReadingEntry entry : newEntries) {
            refsNeeded.add(RoundReadingEvidenceSupport.evidenceRefKey(entry));
        }
        Map<String, byte[]> transcodings = new LinkedHashMap<>();
        for (String ref : refsNeeded) {
            EvidenceUploadPart part = multipart.evidenceByRef().get(ref);
            try {
                transcodings.put(ref, evidenceService.transcodeBytes(part.body(), part.partName(), maxFile));
            } catch (LogbookException ex) {
                throw ex;
            } catch (RuntimeException ex) {
                throw ex;
            }
        }
        Set<String> uploadedKeys = new LinkedHashSet<>();
        InsertCommitResult commitResult;
        try {
            Map<String, String> refToKey = new HashMap<>();
            for (String ref : refsNeeded) {
                String key = evidenceService.storeJpeg(
                        preflight.equipment().getSiteId(),
                        preflight.equipment().getLineId(),
                        preflight.equipment().getId(),
                        transcodings.get(ref));
                uploadedKeys.add(key);
                refToKey.put(ref, key);
            }
            commitResult = transactionTemplate.execute(
                    status -> runInsert(idempotencyKey, actorId, request, preflight, existingIdentities, refToKey));
        } catch (RuntimeException ex) {
            for (String key : uploadedKeys) {
                evidenceService.deleteQuietly(key);
            }
            throw ex;
        }
        try {
            Set<String> orphanKeys = new HashSet<>(uploadedKeys);
            orphanKeys.removeAll(commitResult.committedObjectKeys());
            for (String key : orphanKeys) {
                evidenceService.deleteQuietly(key);
            }
        } catch (RuntimeException ex) {
            // never rethrow duplicate-loss cleanup
        }
        SubmitRoundReadingsResponse response = commitResult.response();
        if (response.insertedCount() == 0) {
            return response;
        }
        try {
            response = dispatchReviews(commitResult, response);
        } catch (RuntimeException ex) {
            // never rethrow review dispatch
        }
        return response;
    }

    private SubmitRoundReadingsResponse dispatchReviews(
            InsertCommitResult commitResult, SubmitRoundReadingsResponse response) {
        if (!properties.getEvidenceReview().isConfigured()) {
            return response;
        }
        Map<String, List<ActuallyInsertedRow>> byKey = new LinkedHashMap<>();
        for (ActuallyInsertedRow row : commitResult.actuallyInserted()) {
            byKey.computeIfAbsent(row.objectKey(), k -> new ArrayList<>()).add(row);
        }
        List<ReviewJob> jobs = new ArrayList<>();
        for (var entry : byKey.entrySet()) {
            List<VisionReadingContext> contexts = entry.getValue().stream()
                    .map(r -> new VisionReadingContext(r.readingId(), r.parameterName(), r.unit(), r.valueText()))
                    .toList();
            jobs.add(new ReviewJob(entry.getKey(), contexts));
        }
        Set<UUID> skipped = reviewWorker.enqueueOrMarkSkipped(jobs);
        if (skipped.isEmpty()) {
            return response;
        }
        Map<UUID, EvidenceReviewView> overrides = new HashMap<>();
        for (UUID id : skipped) {
            overrides.put(id, LogbookEvidenceReviewWorker.skippedView());
        }
        return applyReviewOverrides(response, overrides);
    }

    private InsertCommitResult runInsert(
            String idempotencyKey,
            String actorId,
            SubmitRoundReadingsRequest request,
            PreflightContext preflight,
            Set<String> existingIdentities,
            Map<String, String> refToKey) {
        readingJdbcRepository.acquireIdempotencyKeyLock(idempotencyKey);
        LogbookEquipment equipment = loadActiveEquipment(request.equipmentId());
        assertLineLive(equipment);
        assertIdempotencyActorMatch(idempotencyKey, actorId, equipment.getId());
        boolean reviewActive = properties.getEvidenceReview().isConfigured();
        Instant recordedAt = clock.instant();
        List<ActuallyInsertedRow> insertedRows = new ArrayList<>();
        Set<String> committedKeys = new HashSet<>();
        int inserted = 0;
        int deduplicated = 0;
        for (PreparedReadingEntry entry : preflight.prepared()) {
            String evidenceKey;
            if (existingIdentities.contains(entry.identityKey())) {
                evidenceKey = preflight.existingRows().stream()
                        .filter(r -> AdhocReadingEntrySupport.parameterIdentityFromReading(
                                        r.getParameterId(), r.getAdhocName())
                                .equals(entry.identityKey()))
                        .map(LogbookReading::getEvidenceObjectKey)
                        .filter(k -> k != null && !k.isBlank())
                        .findFirst()
                        .orElse(null);
            } else {
                String ref = RoundReadingEvidenceSupport.evidenceRefKey(entry);
                evidenceKey = refToKey.get(ref);
            }
            UUID readingId = idGenerator.newId();
            boolean ok = readingJdbcRepository.insertReading(
                    readingId,
                    equipment.getSiteId(),
                    equipment.getLineId(),
                    equipment.getId(),
                    entry.parameterId(),
                    entry.adhocName(),
                    entry.adhocUnit(),
                    entry.valueText(),
                    entry.valueNumeric(),
                    actorId,
                    recordedAt,
                    request.clientCapturedAt(),
                    evidenceKey,
                    idempotencyKey);
            if (ok) {
                inserted++;
                if (evidenceKey != null) {
                    committedKeys.add(evidenceKey);
                }
                String name = entry.isUnregistered()
                        ? entry.adhocName()
                        : preflight.parameterById().get(entry.parameterId()).getName();
                String unit = entry.isUnregistered()
                        ? entry.adhocUnit()
                        : preflight.parameterById().get(entry.parameterId()).getUnit();
                EvidenceReviewView reviewView = reviewActive
                        ? LogbookEvidenceReviewWorker.pendingView()
                        : LogbookEvidenceReviewWorker.unavailableView();
                reviewRepository.insertReview(
                        readingId,
                        reviewView.verdict(),
                        reviewView.issues(),
                        null,
                        reviewActive ? null : clock.instant());
                insertedRows.add(new ActuallyInsertedRow(readingId, evidenceKey, name, unit, entry.valueText()));
            } else {
                deduplicated++;
            }
        }
        List<LogbookReading> saved = readingRepository.findByIdempotencyKeyOrderByRecordedAtAsc(idempotencyKey);
        Map<UUID, EvidenceReviewView> reviews = reviewRepository.findByReadingIds(
                saved.stream().map(LogbookReading::getId).toList());
        SubmitRoundReadingsResponse response = buildSubmitResponse(
                idempotencyKey,
                equipment,
                actorId,
                recordedAt,
                inserted,
                deduplicated,
                saved,
                preflight.parameterById(),
                reviews);
        return new InsertCommitResult(response, List.copyOf(insertedRows), Set.copyOf(committedKeys));
    }

    private SubmitRoundReadingsResponse buildResponseFromExisting(
            String idempotencyKey, PreflightContext preflight, String actorId, SubmitRoundReadingsRequest request) {
        List<LogbookReading> saved = readingRepository.findByIdempotencyKeyOrderByRecordedAtAsc(idempotencyKey);
        Map<UUID, EvidenceReviewView> reviews = reviewRepository.findByReadingIds(
                saved.stream().map(LogbookReading::getId).toList());
        Instant recordedAt = saved.isEmpty() ? clock.instant() : saved.getFirst().getRecordedAt();
        return buildSubmitResponse(
                idempotencyKey,
                preflight.equipment(),
                actorId,
                recordedAt,
                0,
                preflight.prepared().size(),
                saved,
                preflight.parameterById(),
                reviews);
    }

    private PreflightContext runPreflight(
            String actorId, SubmitRoundReadingsRequest request, String idempotencyKey) {
        LogbookEquipment equipment = equipmentRepository
                .findById(request.equipmentId())
                .orElseThrow(() -> new LogbookException(
                        LogbookErrorCode.EQUIPMENT_NOT_FOUND, "Logbook equipment not found", HttpStatus.NOT_FOUND));
        if (!equipment.isActive()) {
            throw new LogbookException(
                    LogbookErrorCode.EQUIPMENT_INACTIVE,
                    "Logbook equipment is inactive",
                    HttpStatus.UNPROCESSABLE_ENTITY,
                    List.of(new LogbookErrorResponse.FieldErrorDetail("equipmentId", "equipment must be active")));
        }
        if (!livenessService.isLineLive(equipment.getSiteId(), equipment.getLineId())) {
            throw new LogbookException(
                    LogbookErrorCode.LINE_NOT_ACTIVE,
                    "Site and line must be ACTIVE for round reading submissions",
                    HttpStatus.UNPROCESSABLE_ENTITY);
        }
        List<LogbookReading> existing =
                readingRepository.findByIdempotencyKeyOrderByRecordedAtAsc(idempotencyKey);
        boolean conflict = existing.stream()
                .anyMatch(r -> !r.getRecordedBy().equals(actorId) || !r.getEquipmentId().equals(equipment.getId()));
        if (conflict) {
            throw new LogbookException(
                    LogbookErrorCode.IDEMPOTENCY_KEY_CONFLICT,
                    "Idempotency key already used for a different actor or equipment",
                    HttpStatus.CONFLICT);
        }
        Map<UUID, LogbookParameter> parameterById = loadParameters(equipment.getId());
        List<PreparedReadingEntry> prepared =
                AdhocReadingEntrySupport.prepareEntries(
                        request.entries(),
                        parameterById,
                        valueParser,
                        properties.getReadings().getMaxAdhocPerSubmission());
        if (prepared.isEmpty()) {
            throw new LogbookException(
                    LogbookErrorCode.EMPTY_READING_SUBMISSION,
                    "At least one non-empty reading value is required",
                    HttpStatus.UNPROCESSABLE_ENTITY,
                    List.of(new LogbookErrorResponse.FieldErrorDetail(
                            "entries", "must contain at least one non-blank value")));
        }
        Set<String> existingIdentities = existing.stream()
                .map(r -> AdhocReadingEntrySupport.parameterIdentityFromReading(
                        r.getParameterId(), r.getAdhocName()))
                .collect(Collectors.toSet());
        boolean idempotencyCommitted = prepared.stream()
                .allMatch(entry -> existingIdentities.contains(entry.identityKey()));
        return new PreflightContext(
                equipment, parameterById, prepared, idempotencyCommitted, existing, existingIdentities);
    }

    private LogbookEquipment loadActiveEquipment(UUID equipmentId) {
        LogbookEquipment equipment = equipmentRepository
                .findById(equipmentId)
                .orElseThrow(() -> new LogbookException(
                        LogbookErrorCode.EQUIPMENT_NOT_FOUND, "Logbook equipment not found", HttpStatus.NOT_FOUND));
        if (!equipment.isActive()) {
            throw new LogbookException(
                    LogbookErrorCode.EQUIPMENT_INACTIVE,
                    "Logbook equipment is inactive",
                    HttpStatus.UNPROCESSABLE_ENTITY,
                    List.of(new LogbookErrorResponse.FieldErrorDetail("equipmentId", "equipment must be active")));
        }
        return equipment;
    }

    private void assertLineLive(LogbookEquipment equipment) {
        if (!livenessService.isLineLive(equipment.getSiteId(), equipment.getLineId())) {
            throw new LogbookException(
                    LogbookErrorCode.LINE_NOT_ACTIVE,
                    "Site and line must be ACTIVE for round reading submissions",
                    HttpStatus.UNPROCESSABLE_ENTITY);
        }
    }

    private void assertIdempotencyActorMatch(String idempotencyKey, String actorId, UUID equipmentId) {
        List<LogbookReading> existing =
                readingRepository.findByIdempotencyKeyOrderByRecordedAtAsc(idempotencyKey);
        boolean conflict = existing.stream()
                .anyMatch(r -> !r.getRecordedBy().equals(actorId) || !r.getEquipmentId().equals(equipmentId));
        if (conflict) {
            throw new LogbookException(
                    LogbookErrorCode.IDEMPOTENCY_KEY_CONFLICT,
                    "Idempotency key already used for a different actor or equipment",
                    HttpStatus.CONFLICT);
        }
    }

    private Map<UUID, LogbookParameter> loadParameters(UUID equipmentId) {
        Map<UUID, LogbookParameter> map = new HashMap<>();
        for (LogbookParameter param : parameterRepository.findByEquipmentIdOrderByNameAsc(equipmentId)) {
            map.put(param.getId(), param);
        }
        return map;
    }

    private static SubmitRoundReadingsResponse buildSubmitResponse(
            String idempotencyKey,
            LogbookEquipment equipment,
            String actorId,
            Instant recordedAt,
            int inserted,
            int deduplicated,
            List<LogbookReading> saved,
            Map<UUID, LogbookParameter> parameterById,
            Map<UUID, EvidenceReviewView> reviewsById) {
        List<SubmitRoundReadingsResponse.RecordedReadingItem> items = saved.stream()
                .map(row -> toRecordedItem(row, parameterById, reviewsById.get(row.getId())))
                .toList();
        return new SubmitRoundReadingsResponse(
                idempotencyKey,
                equipment.getId(),
                equipment.getSiteId(),
                equipment.getLineId(),
                actorId,
                recordedAt,
                inserted,
                deduplicated,
                items);
    }

    private static SubmitRoundReadingsResponse.RecordedReadingItem toRecordedItem(
            LogbookReading row, Map<UUID, LogbookParameter> parameterById, EvidenceReviewView review) {
        boolean unregistered = row.getParameterId() == null;
        LogbookParameter param = row.getParameterId() == null ? null : parameterById.get(row.getParameterId());
        String name = unregistered ? row.getAdhocName() : (param == null ? null : param.getName());
        String unit = unregistered ? row.getAdhocUnit() : (param == null ? null : param.getUnit());
        boolean hasEvidence = row.getEvidenceObjectKey() != null && !row.getEvidenceObjectKey().isBlank();
        String evidenceUrl = hasEvidence ? evidenceUrl(row.getId()) : null;
        return new SubmitRoundReadingsResponse.RecordedReadingItem(
                row.getId(),
                row.getParameterId(),
                name,
                unit,
                unregistered,
                row.getValueText(),
                row.getValueNumeric(),
                row.getRecordedAt(),
                row.getClientCapturedAt(),
                hasEvidence,
                evidenceUrl,
                review);
    }

    private static SubmitRoundReadingsResponse applyReviewOverrides(
            SubmitRoundReadingsResponse response, Map<UUID, EvidenceReviewView> overrides) {
        List<SubmitRoundReadingsResponse.RecordedReadingItem> items = response.readings().stream()
                .map(item -> {
                    EvidenceReviewView override = overrides.get(item.id());
                    if (override == null) {
                        return item;
                    }
                    return new SubmitRoundReadingsResponse.RecordedReadingItem(
                            item.id(),
                            item.parameterId(),
                            item.parameterName(),
                            item.unit(),
                            item.unregistered(),
                            item.valueText(),
                            item.valueNumeric(),
                            item.recordedAt(),
                            item.clientCapturedAt(),
                            item.hasEvidence(),
                            item.evidenceUrl(),
                            override);
                })
                .toList();
        return new SubmitRoundReadingsResponse(
                response.idempotencyKey(),
                response.equipmentId(),
                response.siteId(),
                response.lineId(),
                response.recordedBy(),
                response.recordedAt(),
                response.insertedCount(),
                response.deduplicatedCount(),
                items);
    }

    private static String requireActorId(ActorContext actor) {
        if (actor == null || actor.actorId() == null || actor.actorId().isBlank()) {
            throw new LogbookException(
                    LogbookErrorCode.VALIDATION_FAILED, "Request validation failed", HttpStatus.BAD_REQUEST);
        }
        return actor.actorId();
    }

    static String resolveIdempotencyKey(SubmitRoundReadingsRequest request, String header) {
        String body = request.submissionId() == null ? "" : request.submissionId().trim();
        String hdr = header == null ? "" : header.trim();
        if (!body.isEmpty() && !hdr.isEmpty() && !body.equals(hdr)) {
            throw new LogbookException(
                    LogbookErrorCode.VALIDATION_FAILED,
                    "Request validation failed",
                    HttpStatus.BAD_REQUEST,
                    List.of(new LogbookErrorResponse.FieldErrorDetail(
                            "submissionId", "must match Idempotency-Key header when both are provided")));
        }
        String key = !hdr.isEmpty() ? hdr : body;
        if (key.isEmpty()) {
            throw new LogbookException(
                    LogbookErrorCode.VALIDATION_FAILED,
                    "Request validation failed",
                    HttpStatus.BAD_REQUEST,
                    List.of(new LogbookErrorResponse.FieldErrorDetail(
                            "submissionId", "submissionId or Idempotency-Key header is required")));
        }
        if (key.length() > 128) {
            throw new LogbookException(
                    LogbookErrorCode.VALIDATION_FAILED,
                    "Request validation failed",
                    HttpStatus.BAD_REQUEST,
                    List.of(new LogbookErrorResponse.FieldErrorDetail("submissionId", "must be at most 128 characters")));
        }
        return key;
    }

    private static String evidenceUrl(UUID readingId) {
        return "/api/logbook/readings/" + readingId + "/evidence";
    }

    private record PreflightContext(
            LogbookEquipment equipment,
            Map<UUID, LogbookParameter> parameterById,
            List<PreparedReadingEntry> prepared,
            boolean idempotencyCommitted,
            List<LogbookReading> existingRows,
            Set<String> existingIdentities) {}

    private record ActuallyInsertedRow(
            UUID readingId, String objectKey, String parameterName, String unit, String valueText) {}

    private record InsertCommitResult(
            SubmitRoundReadingsResponse response,
            List<ActuallyInsertedRow> actuallyInserted,
            Set<String> committedObjectKeys) {}
}