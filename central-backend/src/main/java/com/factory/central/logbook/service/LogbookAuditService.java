package com.factory.central.logbook.service;

import com.factory.central.access.ActorContextHolder;
import com.factory.central.access.ActorRole;
import com.factory.central.logbook.LogbookIdGenerator;
import com.factory.central.logbook.domain.LogbookReading;
import com.factory.central.logbook.persistence.LogbookAuditJdbcRepository;
import com.factory.central.logbook.persistence.LogbookCorrectionJdbcRepository;
import com.factory.central.logbook.persistence.LogbookEvidenceReviewJdbcRepository;
import com.factory.central.logbook.persistence.LogbookReadingJdbcRepository;
import com.factory.central.logbook.web.dto.LogbookCorrectionDtos.LogbookAuditEventItem;
import com.factory.central.logbook.web.dto.LogbookCorrectionDtos.LogbookAuditPageResponse;
import com.factory.central.logbook.web.dto.LogbookReadingDtos.EvidenceReviewView;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Clock;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class LogbookAuditService {

    private final LogbookAuditJdbcRepository auditRepository;
    private final LogbookReadingJdbcRepository readingRepository;
    private final LogbookCorrectionJdbcRepository correctionJdbcRepository;
    private final LogbookEvidenceReviewJdbcRepository evidenceReviewRepository;
    private final LogbookIdGenerator idGenerator;
    private final Clock clock;
    private final ObjectMapper objectMapper;

    public LogbookAuditService(
            LogbookAuditJdbcRepository auditRepository,
            LogbookReadingJdbcRepository readingRepository,
            LogbookCorrectionJdbcRepository correctionJdbcRepository,
            LogbookEvidenceReviewJdbcRepository evidenceReviewRepository,
            LogbookIdGenerator idGenerator,
            Clock clock,
            ObjectMapper objectMapper) {
        this.auditRepository = auditRepository;
        this.readingRepository = readingRepository;
        this.correctionJdbcRepository = correctionJdbcRepository;
        this.evidenceReviewRepository = evidenceReviewRepository;
        this.idGenerator = idGenerator;
        this.clock = clock;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public void record(
            String kind,
            String action,
            String siteId,
            String lineId,
            String entityId,
            String actorId,
            String summary,
            Map<String, Object> details) {
        String detailsJson = null;
        if (details != null && !details.isEmpty()) {
            try {
                detailsJson = objectMapper.writeValueAsString(details);
            } catch (JsonProcessingException ignored) {
                detailsJson = null;
            }
        }
        auditRepository.insert(
                idGenerator.newId(),
                kind,
                action,
                siteId,
                lineId,
                entityId,
                actorId,
                summary,
                detailsJson,
                clock.instant());
    }

    public void recordCurrentActor(
            String kind,
            String action,
            String siteId,
            String lineId,
            String entityId,
            String summary,
            Map<String, Object> details) {
        record(kind, action, siteId, lineId, entityId, currentActorId(), summary, details);
    }

    @Transactional(readOnly = true)
    public LogbookAuditPageResponse page(
            String kind,
            String siteId,
            String lineId,
            String actorId,
            Instant from,
            Instant to,
            int page,
            int size) {
        long total = auditRepository.countPage(kind, siteId, lineId, actorId, from, to);
        int totalPages = size <= 0 ? 0 : (int) Math.ceil(total / (double) size);
        List<LogbookAuditEventItem> items = auditRepository.findPage(kind, siteId, lineId, actorId, from, to, page * size, size);
        items = enrichCorrectionEvidence(items);
        return new LogbookAuditPageResponse(items, page, size, total, totalPages);
    }

    private List<LogbookAuditEventItem> enrichCorrectionEvidence(List<LogbookAuditEventItem> items) {
        Set<UUID> readingIds = new HashSet<>();
        for (LogbookAuditEventItem item : items) {
            if (!isCorrectionKind(item.kind())) {
                continue;
            }
            parseReadingId(item.detailsJson()).ifPresent(readingIds::add);
        }
        Map<UUID, EvidenceReviewView> reviews =
                readingIds.isEmpty() ? Map.of() : evidenceReviewRepository.findByReadingIds(readingIds);
        return items.stream().map(item -> enrichOne(item, reviews)).toList();
    }

    private LogbookAuditEventItem enrichOne(LogbookAuditEventItem item, Map<UUID, EvidenceReviewView> reviews) {
        if (!isCorrectionKind(item.kind())) {
            return item;
        }
        Optional<UUID> readingId = parseReadingId(item.detailsJson());
        if (readingId.isEmpty()) {
            return item;
        }
        UUID id = readingId.get();
        boolean live = readingRepository.findById(id).isPresent();
        ActorRole role = ActorContextHolder.current().role();
        if (!live && role != ActorRole.ONBOARDING_ADMIN) {
            return item;
        }
        Optional<String> key = resolveEvidenceKey(id, live, role);
        if (key.isEmpty()) {
            return item;
        }
        String evidenceUrl = "/api/logbook/readings/" + id + "/evidence";
        EvidenceReviewView review = reviews.get(id);
        return new LogbookAuditEventItem(
                item.id(),
                item.kind(),
                item.action(),
                item.siteId(),
                item.lineId(),
                item.entityId(),
                item.actorId(),
                item.summary(),
                item.detailsJson(),
                item.occurredAt(),
                evidenceUrl,
                review);
    }

    private Optional<String> resolveEvidenceKey(UUID readingId, boolean live, ActorRole role) {
        if (live) {
            return readingRepository
                    .findById(readingId)
                    .map(LogbookReading::getEvidenceObjectKey)
                    .filter(k -> k != null && !k.isBlank());
        }
        if (role != ActorRole.ONBOARDING_ADMIN) {
            return Optional.empty();
        }
        return correctionJdbcRepository.findLatestCorrectionEvidenceKey(readingId).filter(k -> !k.isBlank());
    }

    private static boolean isCorrectionKind(String kind) {
        return "correction_requested".equals(kind)
                || "correction_approved".equals(kind)
                || "correction_rejected".equals(kind);
    }

    private Optional<UUID> parseReadingId(String detailsJson) {
        if (detailsJson == null || detailsJson.isBlank()) {
            return Optional.empty();
        }
        try {
            JsonNode node = objectMapper.readTree(detailsJson);
            JsonNode idNode = node.get("readingId");
            if (idNode == null || idNode.isNull()) {
                return Optional.empty();
            }
            return Optional.of(UUID.fromString(idNode.asText()));
        } catch (Exception ex) {
            return Optional.empty();
        }
    }

    public static String currentActorId() {
        String id = ActorContextHolder.current().actorId();
        return id == null || id.isBlank() ? "system" : id;
    }
}