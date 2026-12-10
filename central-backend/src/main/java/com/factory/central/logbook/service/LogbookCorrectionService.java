package com.factory.central.logbook.service;

import com.factory.central.access.ActorContext;
import com.factory.central.access.ActorRole;
import com.factory.central.logbook.LogbookIdGenerator;
import com.factory.central.logbook.domain.LogbookErrorCode;
import com.factory.central.logbook.domain.LogbookErrorResponse;
import com.factory.central.logbook.domain.LogbookException;
import com.factory.central.logbook.persistence.LogbookCorrectionJdbcRepository;
import com.factory.central.logbook.persistence.LogbookCorrectionJdbcRepository.CorrectionRequestRow;
import com.factory.central.logbook.persistence.LogbookCorrectionJdbcRepository.ReadingLockRow;
import com.factory.central.logbook.web.dto.LogbookCorrectionDtos.CorrectionRequestItem;
import com.factory.central.logbook.web.dto.LogbookCorrectionDtos.CorrectionRequestPageResponse;
import com.factory.central.logbook.web.dto.LogbookCorrectionDtos.CreateCorrectionRequest;
import com.factory.central.logbook.web.dto.LogbookCorrectionDtos.CreateCorrectionRequestResponse;
import com.factory.central.logbook.web.dto.LogbookCorrectionDtos.ReviewCorrectionRequest;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class LogbookCorrectionService {

    private final LogbookCorrectionJdbcRepository correctionRepository;
    private final ReadingValueParser valueParser;
    private final LogbookIdGenerator idGenerator;
    private final LogbookAuditService auditService;
    private final Clock clock;

    public LogbookCorrectionService(
            LogbookCorrectionJdbcRepository correctionRepository,
            ReadingValueParser valueParser,
            LogbookIdGenerator idGenerator,
            LogbookAuditService auditService,
            Clock clock) {
        this.correctionRepository = correctionRepository;
        this.valueParser = valueParser;
        this.idGenerator = idGenerator;
        this.auditService = auditService;
        this.clock = clock;
    }

    @Transactional
    public CreateCorrectionRequestResponse createRequest(ActorContext actor, CreateCorrectionRequest request) {
        String actorId = requireActorId(actor);
        String action = normalizeAction(request.action());
        ReadingLockRow reading = correctionRepository
                .findReadingForShare(request.readingId())
                .orElseThrow(() -> new LogbookException(
                        LogbookErrorCode.READING_NOT_FOUND, "Reading not found", HttpStatus.NOT_FOUND));
        assertCorrectionScope(actor, reading, actorId);
        String reason = validateReason(request.reason());
        String proposedText = null;
        Double proposedNumeric = null;
        if ("UPDATE".equals(action)) {
            proposedText = validateProposedText(request.proposedValueText());
            proposedNumeric = valueParser.requireFiniteNumeric(proposedText, "proposedValueText");
        }
        UUID requestId = idGenerator.newId();
        Instant requestedAt = clock.instant();
        try {
            correctionRepository.insertRequest(
                    requestId,
                    reading.id(),
                    reading.siteId(),
                    reading.lineId(),
                    action,
                    proposedText,
                    proposedNumeric,
                    reason,
                    actorId,
                    requestedAt);
        } catch (DataIntegrityViolationException ex) {
            if (isPendingUniqueViolation(ex)) {
                throw new LogbookException(
                        LogbookErrorCode.CORRECTION_ALREADY_PENDING,
                        "A pending correction request already exists for this reading",
                        HttpStatus.CONFLICT,
                        List.of(new LogbookErrorResponse.FieldErrorDetail(
                                "readingId", "a pending correction request already exists for this reading")));
            }
            throw ex;
        }
        auditService.record(
                "correction_requested",
                "REQUESTED",
                reading.siteId(),
                reading.lineId(),
                requestId.toString(),
                actorId,
                "Correction " + action + " requested for reading " + reading.id(),
                Map.of(
                        "readingId", reading.id().toString(),
                        "action", action,
                        "reason", reason));
        return new CreateCorrectionRequestResponse(requestId, reading.id(), "PENDING", requestedAt);
    }

    @Transactional
    public CorrectionRequestItem approve(ActorContext admin, UUID requestId, ReviewCorrectionRequest review) {
        String adminId = requireActorId(admin);
        CorrectionRequestRow req = correctionRepository
                .findRequestById(requestId)
                .orElseThrow(() -> notFoundRequest());
        assertNotSelfReview(adminId, req.requestedBy());
        Optional<ReadingLockRow> locked =
                correctionRepository.findReadingForUpdate(req.readingId());
        String reviewNote = blankToNull(review == null ? null : review.reviewNote());
        Instant reviewedAt = clock.instant();
        int transitioned = transitionPending(req.id(), "APPROVED", adminId, reviewedAt, reviewNote);
        if (transitioned != 1) {
            throw notPending();
        }
        ReadingLockRow reading = locked.orElseThrow(() -> new LogbookException(
                LogbookErrorCode.READING_NOT_FOUND, "Reading not found", HttpStatus.NOT_FOUND));
        correctionRepository.enableReadingCorrectionFlag();
        UUID correctionId = idGenerator.newId();
        String newText = null;
        Double newNumeric = null;
        if ("UPDATE".equals(req.action())) {
            newText = req.proposedValueText();
            newNumeric = req.proposedValueNumeric();
        }
        correctionRepository.insertCorrectionSnapshot(
                correctionId,
                reading.id(),
                req.action(),
                req.id(),
                reading.equipmentId(),
                reading.parameterId(),
                reading.adhocName(),
                reading.adhocUnit(),
                reading.recordedBy(),
                reading.recordedAt(),
                reading.valueText(),
                reading.valueNumeric(),
                newText,
                newNumeric,
                reading.evidenceObjectKey(),
                adminId,
                reviewedAt);
        if ("UPDATE".equals(req.action())) {
            int rows = correctionRepository.updateReadingValue(
                    reading.id(), newText, newNumeric, adminId);
            if (rows != 1) {
                throw new LogbookException(
                        LogbookErrorCode.READING_NOT_FOUND, "Reading not found", HttpStatus.NOT_FOUND);
            }
        } else {
            int rows = correctionRepository.deleteReading(reading.id());
            if (rows != 1) {
                throw new LogbookException(
                        LogbookErrorCode.READING_NOT_FOUND, "Reading not found", HttpStatus.NOT_FOUND);
            }
        }
        auditService.record(
                "correction_approved",
                "APPROVED",
                req.siteId(),
                req.lineId(),
                req.id().toString(),
                adminId,
                "Approved correction " + req.action() + " for reading " + req.readingId(),
                Map.of("requestId", req.id().toString(), "readingId", req.readingId().toString()));
        return correctionRepository
                .findAdminQueueItemById(req.id())
                .orElseThrow(() -> notFoundRequest());
    }

    @Transactional
    public CorrectionRequestItem reject(ActorContext admin, UUID requestId, ReviewCorrectionRequest review) {
        String adminId = requireActorId(admin);
        CorrectionRequestRow req = correctionRepository
                .findRequestById(requestId)
                .orElseThrow(() -> notFoundRequest());
        assertNotSelfReview(adminId, req.requestedBy());
        String reviewNote = blankToNull(review == null ? null : review.reviewNote());
        Instant reviewedAt = clock.instant();
        int transitioned = transitionPending(req.id(), "REJECTED", adminId, reviewedAt, reviewNote);
        if (transitioned != 1) {
            throw notPending();
        }
        auditService.record(
                "correction_rejected",
                "REJECTED",
                req.siteId(),
                req.lineId(),
                req.id().toString(),
                adminId,
                "Rejected correction for reading " + req.readingId(),
                Map.of("requestId", req.id().toString(), "reviewNote", reviewNote == null ? "" : reviewNote));
        return correctionRepository
                .findAdminQueueItemById(req.id())
                .orElseThrow(() -> notFoundRequest());
    }

    @Transactional(readOnly = true)
    public CorrectionRequestPageResponse listAdmin(
            String status, String siteId, String lineId, int page, int size) {
        String normalizedStatus = normalizeStatus(status);
        long total = correctionRepository.countAdminQueue(normalizedStatus, siteId, lineId);
        int totalPages = size <= 0 ? 0 : (int) Math.ceil(total / (double) size);
        List<CorrectionRequestItem> items =
                correctionRepository.findAdminQueue(normalizedStatus, siteId, lineId, page * size, size);
        return new CorrectionRequestPageResponse(items, page, size, total, totalPages);
    }

    private int transitionPending(UUID id, String target, String reviewedBy, Instant reviewedAt, String reviewNote) {
        try {
            return correctionRepository.casTransition(id, target, reviewedBy, reviewedAt, reviewNote);
        } catch (DataIntegrityViolationException ex) {
            if (isSelfReviewViolation(ex)) {
                throw new LogbookException(
                        LogbookErrorCode.CORRECTION_SELF_APPROVAL_FORBIDDEN,
                        "Reviewer cannot approve or reject their own correction request",
                        HttpStatus.FORBIDDEN);
            }
            throw ex;
        }
    }

    private void assertCorrectionScope(ActorContext actor, ReadingLockRow reading, String actorId) {
        ActorRole role = actor.role();
        if (role == ActorRole.OPERATOR) {
            if (!reading.recordedBy().equals(actorId)) {
                throw scopeForbidden();
            }
            return;
        }
        if (role == ActorRole.SUPERVISOR) {
            if (reading.recordedBy().equals(actorId)) {
                return;
            }
            if (correctionRepository.supervisorAssigned(actorId, reading.recordedBy(), reading.siteId())) {
                return;
            }
            throw scopeForbidden();
        }
        throw scopeForbidden();
    }

    private static void assertNotSelfReview(String reviewerId, String requestedBy) {
        if (reviewerId.equals(requestedBy)) {
            throw new LogbookException(
                    LogbookErrorCode.CORRECTION_SELF_APPROVAL_FORBIDDEN,
                    "Reviewer cannot approve or reject their own correction request",
                    HttpStatus.FORBIDDEN);
        }
    }

    private static String normalizeAction(String action) {
        if (action == null) {
            throw actionInvalid();
        }
        String normalized = action.trim().toUpperCase();
        if ("UPDATE".equals(normalized) || "DELETE".equals(normalized)) {
            return normalized;
        }
        throw actionInvalid();
    }

    private static String normalizeStatus(String status) {
        if (status == null || status.isBlank()) {
            return "PENDING";
        }
        String normalized = status.trim().toUpperCase();
        if ("PENDING".equals(normalized) || "APPROVED".equals(normalized) || "REJECTED".equals(normalized)) {
            return normalized;
        }
        throw new LogbookException(
                LogbookErrorCode.INVALID_PARAMETER,
                "Invalid value for parameter 'status'",
                HttpStatus.BAD_REQUEST);
    }

    private static String validateReason(String reason) {
        if (reason == null || reason.isBlank()) {
            throw new LogbookException(
                    LogbookErrorCode.CORRECTION_REASON_REQUIRED,
                    "Correction reason is required",
                    HttpStatus.UNPROCESSABLE_ENTITY,
                    List.of(new LogbookErrorResponse.FieldErrorDetail("reason", "must not be blank")));
        }
        return reason.trim();
    }

    private static String validateProposedText(String proposedValueText) {
        if (proposedValueText == null || proposedValueText.isBlank()) {
            throw new LogbookException(
                    LogbookErrorCode.CORRECTION_PROPOSED_VALUE_REQUIRED,
                    "Proposed value is required for UPDATE corrections",
                    HttpStatus.UNPROCESSABLE_ENTITY,
                    List.of(new LogbookErrorResponse.FieldErrorDetail(
                            "proposedValueText", "must not be blank for UPDATE corrections")));
        }
        return proposedValueText.trim();
    }

    private static String requireActorId(ActorContext actor) {
        if (actor == null || actor.actorId() == null || actor.actorId().isBlank()) {
            throw new IllegalStateException("Actor context missing");
        }
        return actor.actorId();
    }

    private static String blankToNull(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }

    private static boolean isPendingUniqueViolation(DataIntegrityViolationException ex) {
        return sqlState(ex).filter("23505"::equals).isPresent();
    }

    private static boolean isSelfReviewViolation(DataIntegrityViolationException ex) {
        return sqlState(ex).filter("23514"::equals).isPresent();
    }

    private static Optional<String> sqlState(DataIntegrityViolationException ex) {
        Throwable cur = ex;
        while (cur != null) {
            if (cur instanceof SQLException sql && sql.getSQLState() != null) {
                return Optional.of(sql.getSQLState());
            }
            cur = cur.getCause();
        }
        return Optional.empty();
    }

    private static LogbookException actionInvalid() {
        return new LogbookException(
                LogbookErrorCode.CORRECTION_ACTION_INVALID,
                "Correction action must be UPDATE or DELETE",
                HttpStatus.UNPROCESSABLE_ENTITY,
                List.of(new LogbookErrorResponse.FieldErrorDetail("action", "must be UPDATE or DELETE")));
    }

    private static LogbookException scopeForbidden() {
        return new LogbookException(
                LogbookErrorCode.CORRECTION_SCOPE_FORBIDDEN,
                "Actor is not permitted to request a correction for this reading",
                HttpStatus.FORBIDDEN);
    }

    private static LogbookException notFoundRequest() {
        return new LogbookException(
                LogbookErrorCode.CORRECTION_REQUEST_NOT_FOUND,
                "Correction request not found",
                HttpStatus.NOT_FOUND);
    }

    private static LogbookException notPending() {
        return new LogbookException(
                LogbookErrorCode.CORRECTION_REQUEST_NOT_PENDING,
                "Correction request is no longer pending",
                HttpStatus.CONFLICT);
    }
}