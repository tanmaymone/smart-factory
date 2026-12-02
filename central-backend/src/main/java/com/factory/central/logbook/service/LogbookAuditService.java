package com.factory.central.logbook.service;

import com.factory.central.access.ActorContextHolder;
import com.factory.central.logbook.LogbookIdGenerator;
import com.factory.central.logbook.persistence.LogbookAuditJdbcRepository;
import com.factory.central.logbook.web.dto.LogbookCorrectionDtos.LogbookAuditEventItem;
import com.factory.central.logbook.web.dto.LogbookCorrectionDtos.LogbookAuditPageResponse;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class LogbookAuditService {

    private final LogbookAuditJdbcRepository auditRepository;
    private final LogbookIdGenerator idGenerator;
    private final Clock clock;
    private final ObjectMapper objectMapper;

    public LogbookAuditService(
            LogbookAuditJdbcRepository auditRepository,
            LogbookIdGenerator idGenerator,
            Clock clock,
            ObjectMapper objectMapper) {
        this.auditRepository = auditRepository;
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
        var items = auditRepository.findPage(kind, siteId, lineId, actorId, from, to, page * size, size);
        return new LogbookAuditPageResponse(items, page, size, total, totalPages);
    }

    public static String currentActorId() {
        String id = ActorContextHolder.current().actorId();
        return id == null || id.isBlank() ? "system" : id;
    }
}