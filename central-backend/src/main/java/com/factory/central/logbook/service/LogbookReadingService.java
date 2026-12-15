package com.factory.central.logbook.service;

import com.factory.central.access.ActorContext;
import com.factory.central.access.ActorContextHolder;
import com.factory.central.access.ActorRole;
import com.factory.central.logbook.LogbookIdGenerator;
import com.factory.central.logbook.LogbookProperties;
import com.factory.central.logbook.service.AdhocReadingEntrySupport.PreparedReadingEntry;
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
import com.factory.central.logbook.web.dto.LogbookReadingDtos.ReadingSeriesStatsBucket;
import com.factory.central.logbook.web.dto.LogbookReadingDtos.ReadingSeriesStatsSummary;
import com.factory.central.trend.TrendInterval;
import com.factory.central.trend.TrendIntervalException;
import com.factory.central.trend.TrendIntervalParser;
import com.factory.central.logbook.web.dto.LogbookReadingDtos.SubmitRoundReadingsRequest;
import com.factory.central.logbook.storage.LogbookObjectStorage.ObjectMetadata;
import com.factory.central.logbook.storage.LogbookObjectStorage.StoredObject;
import com.factory.central.logbook.web.dto.LogbookReadingDtos.SubmitRoundReadingsResponse;
import com.factory.central.registry.RegistryLivenessService;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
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
    private final LogbookProperties properties;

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
            TransactionTemplate transactionTemplate,
            LogbookProperties properties) {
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
        this.properties = properties;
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
                for (PreparedReadingEntry entry : preflight.prepared()) {
                    boolean ok = readingJdbcRepository.insertReading(
                            idGenerator.newId(),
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

    public ReadingSeriesResponse series(
            UUID qrToken, UUID parameterId, Instant from, Instant to, int limit, String intervalRaw) {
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
        if (intervalRaw != null && !intervalRaw.isBlank()) {
            return seriesWithStats(equipment, parameter, from, to, limit, intervalRaw);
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
                List.copyOf(chronological),
                null,
                null,
                null);
    }

    private ReadingSeriesResponse seriesWithStats(
            LogbookEquipment equipment,
            LogbookParameter parameter,
            Instant from,
            Instant to,
            int limit,
            String intervalRaw) {
        SeriesWindow window = resolveSeriesWindow(from, to);
        TrendInterval interval = parseTrendInterval(intervalRaw);
        assertBucketCap(interval, window);
        ReadingSeriesStatsSummary summary = readingJdbcRepository.findSeriesNumericSummary(
                equipment.getId(), parameter.getId(), window.from(), window.to());
        List<ReadingSeriesStatsBucket> buckets = readingJdbcRepository.findSeriesNumericBuckets(
                equipment.getId(), parameter.getId(), window.from(), window.to(), interval);
        return new ReadingSeriesResponse(
                equipment.getId(),
                equipment.getBusinessId(),
                parameter.getId(),
                parameter.getName(),
                parameter.getUnit(),
                parameter.getMinValue(),
                parameter.getMaxValue(),
                limit,
                false,
                List.of(),
                interval.token(),
                summary,
                buckets);
    }

    private SeriesWindow resolveSeriesWindow(Instant from, Instant to) {
        Instant resolvedTo;
        Instant resolvedFrom;
        if (from == null && to == null) {
            resolvedTo = clock.instant();
            resolvedFrom = resolvedTo.minus(Duration.ofDays(7));
        } else if (from != null && to == null) {
            resolvedFrom = from;
            resolvedTo = clock.instant();
        } else if (from == null) {
            resolvedTo = to;
            resolvedFrom = resolvedTo.minus(Duration.ofHours(1));
        } else {
            resolvedFrom = from;
            resolvedTo = to;
        }
        if (!resolvedFrom.isBefore(resolvedTo)) {
            throw new LogbookException(
                    LogbookErrorCode.INVALID_PARAMETER,
                    "from must be before to",
                    HttpStatus.BAD_REQUEST);
        }
        return new SeriesWindow(resolvedFrom, resolvedTo);
    }

    private static TrendInterval parseTrendInterval(String intervalRaw) {
        try {
            return TrendIntervalParser.parseRequired(intervalRaw);
        } catch (TrendIntervalException ex) {
            throw trendIntervalError(ex);
        }
    }

    private static void assertBucketCap(TrendInterval interval, SeriesWindow window) {
        try {
            interval.assertBucketCap(window.from(), window.to());
        } catch (TrendIntervalException ex) {
            throw trendIntervalError(ex);
        }
    }

    private static LogbookException trendIntervalError(TrendIntervalException ex) {
        return new LogbookException(
                LogbookErrorCode.INVALID_PARAMETER,
                ex.getMessage(),
                HttpStatus.BAD_REQUEST,
                List.of(new LogbookErrorResponse.FieldErrorDetail(ex.field(), ex.getMessage())));
    }

    private record SeriesWindow(Instant from, Instant to) {}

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
            Map<UUID, LogbookParameter> parameterById) {
        List<SubmitRoundReadingsResponse.RecordedReadingItem> items = saved.stream()
                .map(row -> {
                    boolean unregistered = row.getParameterId() == null;
                    LogbookParameter param =
                            row.getParameterId() == null ? null : parameterById.get(row.getParameterId());
                    String name = unregistered ? row.getAdhocName() : (param == null ? null : param.getName());
                    String unit = unregistered ? row.getAdhocUnit() : (param == null ? null : param.getUnit());
                    boolean hasEvidence =
                            row.getEvidenceObjectKey() != null && !row.getEvidenceObjectKey().isBlank();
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

    private record PreflightContext(
            LogbookEquipment equipment,
            Map<UUID, LogbookParameter> parameterById,
            List<PreparedReadingEntry> prepared,
            boolean idempotencyCommitted,
            String existingEvidenceKey) {}
}