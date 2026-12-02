package com.factory.central.logbook.web;

import com.factory.central.logbook.domain.LogbookErrorCode;
import com.factory.central.logbook.domain.LogbookException;
import com.factory.central.logbook.service.LogbookAuditService;
import com.factory.central.logbook.web.dto.LogbookCorrectionDtos.LogbookAuditPageResponse;
import java.time.Instant;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/logbook/admin/audit")
public class LogbookAuditAdminController {

    private final LogbookAuditService auditService;

    public LogbookAuditAdminController(LogbookAuditService auditService) {
        this.auditService = auditService;
    }

    @GetMapping
    public LogbookAuditPageResponse page(
            @RequestParam(required = false) String kind,
            @RequestParam(required = false) String siteId,
            @RequestParam(required = false) String lineId,
            @RequestParam(required = false) String actorId,
            @RequestParam(required = false) Instant from,
            @RequestParam(required = false) Instant to,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size) {
        if (from != null && to != null && from.isAfter(to)) {
            throw new LogbookException(
                    LogbookErrorCode.INVALID_PARAMETER,
                    "Invalid value for parameter 'from'",
                    HttpStatus.BAD_REQUEST);
        }
        int normalizedSize = Math.min(Math.max(size, 1), 200);
        int normalizedPage = Math.max(page, 0);
        return auditService.page(kind, siteId, lineId, actorId, from, to, normalizedPage, normalizedSize);
    }
}