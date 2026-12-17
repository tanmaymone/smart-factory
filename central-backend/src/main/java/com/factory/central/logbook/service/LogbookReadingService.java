package com.factory.central.logbook.service;

import com.factory.central.access.ActorContext;
import com.factory.central.access.ActorContextHolder;
import com.factory.central.access.ActorRole;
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
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class LogbookReadingService {

    private final LogbookEquipmentRepository equipmentRepository;
    private final LogbookParameterRepository parameterRepository;
    private final LogbookReadingRepository readingRepository;
    private final LogbookReadingJdbcRepository readingJdbcRepository;
    private final LogbookCorrectionJdbcRepository correctionJdbcRepository;
    private final LogbookEvidenceService evidenceService;
    private final LogbookRoundReadingSubmitService roundSubmitService;
    private final Clock clock;
    private final TransactionTemplate transactionTemplate;

    public LogbookReadingService(
            LogbookEquipmentRepository equipmentRepository,
            LogbookParameterRepository parameterRepository,
            LogbookReadingRepository readingRepository,
            LogbookReadingJdbcRepository readingJdbcRepository,
            LogbookCorrectionJdbcRepository correctionJdbcRepository,
            LogbookEvidenceService evidenceService,
            LogbookRoundReadingSubmitService roundSubmitService,
            Clock clock,
            TransactionTemplate transactionTemplate) {
        this.equipmentRepository = equipmentRepository;
        this.parameterRepository = parameterRepository;
        this.readingRepository = readingRepository;
        this.readingJdbcRepository = readingJdbcRepository;
        this.correctionJdbcRepository = correctionJdbcRepository;
        this.evidenceService = evidenceService;
        this.roundSubmitService = roundSubmitService;
        this.clock = clock;
        this.transactionTemplate = transactionTemplate;
    }

    public SubmitRoundReadingsResponse submitMultipart(
            ActorContext actor,
            SubmitRoundReadingsRequest request,
            String idempotencyHeader,
            LogbookReadingMultipartParts.ParsedMultipart multipart) {
        return roundSubmitService.submitMultipart(actor, request, idempotencyHeader, multipart);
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
}