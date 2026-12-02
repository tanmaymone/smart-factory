package com.factory.central.logbook.service;

import com.factory.central.access.ActorContext;
import com.factory.central.access.ActorContextHolder;
import com.factory.central.access.ActorRole;
import com.factory.central.logbook.LogbookIdGenerator;
import com.factory.central.logbook.domain.LogbookEquipment;
import com.factory.central.logbook.domain.LogbookErrorCode;
import com.factory.central.logbook.domain.LogbookErrorResponse;
import com.factory.central.logbook.domain.LogbookException;
import com.factory.central.logbook.domain.LogbookParameter;
import com.factory.central.logbook.domain.LogbookReading;
import com.factory.central.logbook.persistence.LogbookCorrectionJdbcRepository;
import com.factory.central.logbook.persistence.LogbookEquipmentRepository;
import com.factory.central.logbook.persistence.LogbookParameterRepository;
import com.factory.central.logbook.persistence.LogbookReadingJdbcRepository;
import com.factory.central.logbook.persistence.LogbookReadingRepository;
import com.factory.central.logbook.web.dto.LogbookReadingDtos.ReadingHistoryPageResponse;
import com.factory.central.logbook.web.dto.LogbookReadingDtos.ReadingSeriesResponse;
import com.factory.central.logbook.web.dto.LogbookReadingDtos.SubmitRoundReadingsRequest;
import com.factory.central.logbook.storage.LogbookObjectStorage.ObjectMetadata;
import com.factory.central.logbook.storage.LogbookObjectStorage.StoredObject;
import com.factory.central.logbook.web.dto.LogbookReadingDtos.SubmitRoundReadingsResponse;
import com.factory.central.registry.RegistryLivenessService;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

@Service
public class LogbookReadingService {

    private final LogbookEquipmentRepository equipmentRepository;
    private final LogbookParameterRepository parameterRepository;
    private final LogbookReadingRepository readingRepository;
    private final LogbookReadingJdbcRepository readingJdbcRepository;
    private final LogbookCorrectionJdbcRepository correctionJdbcRepository;
    private final RegistryLivenessService livenessService;
    private final ReadingValueParser valueParser;
    private final LogbookEvidenceService evidenceService;
    private final LogbookIdGenerator idGenerator;
    private final Clock clock;
    private final TransactionTemplate transactionTemplate;

    public LogbookReadingService(
            LogbookEquipmentRepository equipmentRepository,
            LogbookParameterRepository parameterRepository,
            LogbookReadingRepository readingRepository,
            LogbookReadingJdbcRepository readingJdbcRepository,
            LogbookCorrectionJdbcRepository correctionJdbcRepository,
            RegistryLivenessService livenessService,
            ReadingValueParser valueParser,
            LogbookEvidenceService evidenceService,
            LogbookIdGenerator idGenerator,
            Clock clock,
            TransactionTemplate transactionTemplate) {
        this.equipmentRepository = equipmentRepository;
        this.parameterRepository = parameterRepository;
        this.readingRepository = readingRepository;
        this.readingJdbcRepository = readingJdbcRepository;
        this.correctionJdbcRepository = correctionJdbcRepository;
        this.livenessService = livenessService;
        this.valueParser = valueParser;
        this.evidenceService = evidenceService;
        this.idGenerator = idGenerator;
        this.clock = clock;
        this.transactionTemplate = transactionTemplate;
    }

    public SubmitRoundReadingsResponse submit(
            ActorContext actor, SubmitRoundReadingsRequest request, String idempotencyHeader, MultipartFile evidence) {
        String actorId = requireActorId(actor);
        String idempotencyKey = resolveIdempotencyKey(request, idempotencyHeader);
        PreflightContext preflight = transactionTemplate.execute(
                status -> runPreflight(actorId, request, idempotencyKey));
        boolean hasEvidenceFile = evidence != null && !evidence.isEmpty();
        String evidenceKey = preflight.existingEvidenceKey();
        String uploadedKey = null;
        try {
            if (hasEvidenceFile && preflight.idempotencyCommitted()) {
                // Idempotent retry: never upload a duplicate object.
            } else if (hasEvidenceFile) {
                uploadedKey = evidenceService.processAndStore(
                        preflight.equipment().getSiteId(),
                        preflight.equipment().getLineId(),
                        preflight.equipment().getId(),
                        evidence);
                evidenceKey = uploadedKey;
            }
            final String keyForInsert = evidenceKey;
            SubmitRoundReadingsResponse response = transactionTemplate.execute(status -> {
                readingJdbcRepository.acquireIdempotencyKeyLock(idempotencyKey);
                LogbookEquipment equipment = equipmentRepository
                        .findById(request.equipmentId())
                        .orElseThrow(() -> new LogbookException(
                                LogbookErrorCode.EQUIPMENT_NOT_FOUND,
                                "Logbook equipment not found",
                                HttpStatus.NOT_FOUND));
                if (!equipment.isActive()) {
                    throw new LogbookException(
                            LogbookErrorCode.EQUIPMENT_INACTIVE,
                            "Logbook equipment is inactive",
                            HttpStatus.UNPROCESSABLE_ENTITY,
                            List.of(new LogbookErrorResponse.FieldErrorDetail(
                                    "equipmentId", "equipment must be active")));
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
                        .anyMatch(r -> !r.getRecordedBy().equals(actorId)
                                || !r.getEquipmentId().equals(equipment.getId()));
                if (conflict) {
                    throw new LogbookException(
                            LogbookErrorCode.IDEMPOTENCY_KEY_CONFLICT,
                            "Idempotency key already used for a different actor or equipment",
                            HttpStatus.CONFLICT);
                }
                Instant recordedAt = clock.instant();
                int inserted = 0;
                int deduplicated = 0;
                for (PreparedEntry entry : preflight.prepared()) {
                    boolean ok = readingJdbcRepository.insertReading(
                            idGenerator.newId(),
                            equipment.getSiteId(),
                            equipment.getLineId(),
                            equipment.getId(),
                            entry.parameterId(),
                            entry.valueText(),
                            entry.valueNumeric(),
                            actorId,
                            recordedAt,
                            request.clientCapturedAt(),
                            keyForInsert,
                            idempotencyKey);
                    if (ok) {
                        inserted++;
                    } else {
                        deduplicated++;
                    }
                }
                List<LogbookReading> saved =
                        readingRepository.findByIdempotencyKeyOrderByRecordedAtAsc(idempotencyKey);
                return buildSubmitResponse(
                        idempotencyKey,
                        equipment,
                        actorId,
                        recordedAt,
                        inserted,
                        deduplicated,
                        saved,
                        preflight.parameterById());
            });
            if (response != null
                    && uploadedKey != null
                    && response.insertedCount() == 0
                    && response.deduplicatedCount() > 0) {
                evidenceService.deleteQuietly(uploadedKey);
            }
            return response;
        } catch (RuntimeException ex) {
            if (uploadedKey != null) {
                evidenceService.deleteQuietly(uploadedKey);
            }
            throw ex;
        }
    }

    public StoredObject openEvidence(UUID readingId) {
        String objectKey = transactionTemplate.execute(status -> resolveEvidenceObjectKey(readingId));
        return evidenceService.openEvidence(objectKey);
    }

    public ObjectMetadata statEvidence(UUID readingId) {
        String objectKey = transactionTemplate.execute(status -> resolveEvidenceObjectKey(readingId));
        return evidenceService.statEvidence(objectKey);
    }

    private String resolveEvidenceObjectKey(UUID readingId) {
        Optional<LogbookReading> reading = readingRepository.findById(readingId);
        if (reading.isPresent()) {
            String key = reading.get().getEvidenceObjectKey();
            if (key != null && !key.isBlank()) {
                return key;
            }
            throw new LogbookException(
                    LogbookErrorCode.EVIDENCE_NOT_FOUND, "No evidence for this reading", HttpStatus.NOT_FOUND);
        }
        ActorRole role = ActorContextHolder.current().role();
        if (role == ActorRole.ONBOARDING_ADMIN) {
            Optional<String> fromCorrection = correctionJdbcRepository.findLatestCorrectionEvidenceKey(readingId);
            if (fromCorrection.isPresent() && !fromCorrection.get().isBlank()) {
                return fromCorrection.get();
            }
        }
        throw new LogbookException(
                LogbookErrorCode.READING_NOT_FOUND, "Reading not found", HttpStatus.NOT_FOUND);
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
        List<PreparedEntry> prepared = prepareEntries(request, equipment, parameterById);
        if (prepared.isEmpty()) {
            throw new LogbookException(
                    LogbookErrorCode.EMPTY_READING_SUBMISSION,
                    "At least one non-empty reading value is required",
                    HttpStatus.UNPROCESSABLE_ENTITY,
                    List.of(new LogbookErrorResponse.FieldErrorDetail(
                            "entries", "must contain at least one non-blank value")));
        }
        boolean idempotencyCommitted = !existing.isEmpty();
        String existingEvidenceKey = existing.stream()
                .map(LogbookReading::getEvidenceObjectKey)
                .filter(k -> k != null && !k.isBlank())
                .findFirst()
                .orElse(null);
        return new PreflightContext(equipment, parameterById, prepared, idempotencyCommitted, existingEvidenceKey);
    }

    public ReadingHistoryPageResponse history(
            UUID qrToken, UUID parameterId, Instant from, Instant to, int page, int size) {
        LogbookEquipment equipment = equipmentRepository
                .findByQrToken(qrToken)
                .orElseThrow(() -> new LogbookException(
                        LogbookErrorCode.EQUIPMENT_NOT_FOUND, "Logbook equipment not found", HttpStatus.NOT_FOUND));
        if (parameterId != null) {
            LogbookParameter parameter = parameterRepository
                    .findById(parameterId)
                    .orElseThrow(() -> new LogbookException(
                            LogbookErrorCode.PARAMETER_NOT_FOUND, "Logbook parameter not found", HttpStatus.NOT_FOUND));
            if (!parameter.getEquipmentId().equals(equipment.getId())) {
                throw new LogbookException(
                        LogbookErrorCode.PARAMETER_EQUIPMENT_MISMATCH,
                        "Parameter does not belong to target equipment",
                        HttpStatus.UNPROCESSABLE_ENTITY);
            }
        }
        long total = readingJdbcRepository.countHistory(equipment.getId(), parameterId, from, to);
        int totalPages = size <= 0 ? 0 : (int) Math.ceil(total / (double) size);
        List<ReadingHistoryPageResponse.ReadingHistoryItem> items = readingJdbcRepository.findHistory(
                equipment.getId(), equipment.getBusinessId(), parameterId, from, to, page * size, size);
        return new ReadingHistoryPageResponse(items, page, size, total, totalPages);
    }

    public ReadingSeriesResponse series(UUID qrToken, UUID parameterId, Instant from, Instant to, int limit) {
        LogbookEquipment equipment = equipmentRepository
                .findByQrToken(qrToken)
                .orElseThrow(() -> new LogbookException(
                        LogbookErrorCode.EQUIPMENT_NOT_FOUND, "Logbook equipment not found", HttpStatus.NOT_FOUND));
        LogbookParameter parameter = parameterRepository
                .findById(parameterId)
                .orElseThrow(() -> new LogbookException(
                        LogbookErrorCode.PARAMETER_NOT_FOUND, "Logbook parameter not found", HttpStatus.NOT_FOUND));
        if (!parameter.getEquipmentId().equals(equipment.getId())) {
            throw new LogbookException(
                    LogbookErrorCode.PARAMETER_EQUIPMENT_MISMATCH,
                    "Parameter does not belong to target equipment",
                    HttpStatus.UNPROCESSABLE_ENTITY);
        }
        List<ReadingSeriesResponse.ReadingSeriesPoint> points =
                readingJdbcRepository.findSeriesPoints(equipment.getId(), parameterId, from, to, limit + 1);
        boolean truncated = points.size() > limit;
        if (truncated) {
            points = List.copyOf(points.subList(0, limit));
        }
        List<ReadingSeriesResponse.ReadingSeriesPoint> chronological = new ArrayList<>(points);
        java.util.Collections.reverse(chronological);
        return new ReadingSeriesResponse(
                equipment.getId(),
                equipment.getBusinessId(),
                parameter.getId(),
                parameter.getName(),
                parameter.getUnit(),
                parameter.getMinValue(),
                parameter.getMaxValue(),
                limit,
                truncated,
                List.copyOf(chronological));
    }

    private Map<UUID, LogbookParameter> loadParameters(UUID equipmentId) {
        Map<UUID, LogbookParameter> map = new HashMap<>();
        for (LogbookParameter param : parameterRepository.findByEquipmentIdOrderByNameAsc(equipmentId)) {
            map.put(param.getId(), param);
        }
        return map;
    }

    private List<PreparedEntry> prepareEntries(
            SubmitRoundReadingsRequest request, LogbookEquipment equipment, Map<UUID, LogbookParameter> parameterById) {
        Set<UUID> seen = new HashSet<>();
        List<PreparedEntry> out = new ArrayList<>();
        int index = 0;
        for (SubmitRoundReadingsRequest.ReadingEntryInput entry : request.entries()) {
            index++;
            if (!seen.add(entry.parameterId())) {
                throw new LogbookException(
                        LogbookErrorCode.VALIDATION_FAILED,
                        "Request validation failed",
                        HttpStatus.BAD_REQUEST,
                        List.of(new LogbookErrorResponse.FieldErrorDetail(
                                "entries", "duplicate parameterId in submission")));
            }
            LogbookParameter parameter = parameterById.get(entry.parameterId());
            if (parameter == null) {
                throw new LogbookException(
                        LogbookErrorCode.PARAMETER_NOT_FOUND, "Logbook parameter not found", HttpStatus.NOT_FOUND);
            }
            if (!parameter.isActive()) {
                throw new LogbookException(
                        LogbookErrorCode.PARAMETER_INACTIVE,
                        "Logbook parameter is inactive",
                        HttpStatus.UNPROCESSABLE_ENTITY,
                        List.of(new LogbookErrorResponse.FieldErrorDetail(
                                "entries[" + index + "].parameterId", "parameter must be active")));
            }
            String valueText = entry.valueText() == null ? "" : entry.valueText().trim();
            if (valueText.isEmpty()) {
                continue;
            }
            String field = "entries[" + index + "].valueText";
            Double numeric = valueParser.requireFiniteNumeric(valueText, field);
            out.add(new PreparedEntry(parameter.getId(), valueText, numeric));
        }
        return out;
    }

    private static SubmitRoundReadingsResponse buildSubmitResponse(
            String idempotencyKey,
            LogbookEquipment equipment,
            String actorId,
            Instant recordedAt,
            int inserted,
            int deduplicated,
            List<LogbookReading> saved,
            Map<UUID, LogbookParameter> parameterById) {
        List<SubmitRoundReadingsResponse.RecordedReadingItem> items = saved.stream()
                .map(row -> {
                    LogbookParameter param = parameterById.get(row.getParameterId());
                    String name = param == null ? null : param.getName();
                    boolean hasEvidence =
                            row.getEvidenceObjectKey() != null && !row.getEvidenceObjectKey().isBlank();
                    String evidenceUrl = hasEvidence ? evidenceUrl(row.getId()) : null;
                    return new SubmitRoundReadingsResponse.RecordedReadingItem(
                            row.getId(),
                            row.getParameterId(),
                            name,
                            row.getValueText(),
                            row.getValueNumeric(),
                            row.getRecordedAt(),
                            row.getClientCapturedAt(),
                            hasEvidence,
                            evidenceUrl);
                })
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

    private static String requireActorId(ActorContext actor) {
        if (actor == null || actor.actorId() == null || actor.actorId().isBlank()) {
            throw new LogbookException(
                    LogbookErrorCode.VALIDATION_FAILED, "Request validation failed", HttpStatus.BAD_REQUEST);
        }
        return actor.actorId();
    }

    private static String resolveIdempotencyKey(SubmitRoundReadingsRequest request, String header) {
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

    private record PreparedEntry(UUID parameterId, String valueText, Double valueNumeric) {}

    private record PreflightContext(
            LogbookEquipment equipment,
            Map<UUID, LogbookParameter> parameterById,
            List<PreparedEntry> prepared,
            boolean idempotencyCommitted,
            String existingEvidenceKey) {}
}