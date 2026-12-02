package com.factory.central.logbook.web;

import com.factory.central.access.ActorContextHolder;
import com.factory.central.logbook.service.LogbookCorrectionService;
import com.factory.central.logbook.web.dto.LogbookCorrectionDtos.CorrectionRequestItem;
import com.factory.central.logbook.web.dto.LogbookCorrectionDtos.CorrectionRequestPageResponse;
import com.factory.central.logbook.web.dto.LogbookCorrectionDtos.ReviewCorrectionRequest;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/logbook/admin/correction-requests")
public class LogbookCorrectionAdminController {

    private final LogbookCorrectionService correctionService;

    public LogbookCorrectionAdminController(LogbookCorrectionService correctionService) {
        this.correctionService = correctionService;
    }

    @GetMapping
    public CorrectionRequestPageResponse list(
            @RequestParam(required = false, defaultValue = "PENDING") String status,
            @RequestParam(required = false) String siteId,
            @RequestParam(required = false) String lineId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size) {
        int normalizedSize = Math.min(Math.max(size, 1), 200);
        int normalizedPage = Math.max(page, 0);
        return correctionService.listAdmin(status, siteId, lineId, normalizedPage, normalizedSize);
    }

    @PostMapping("/{id}/approve")
    public CorrectionRequestItem approve(
            @PathVariable UUID id, @RequestBody(required = false) ReviewCorrectionRequest request) {
        return correctionService.approve(ActorContextHolder.current(), id, request);
    }

    @PostMapping("/{id}/reject")
    public CorrectionRequestItem reject(
            @PathVariable UUID id, @RequestBody(required = false) ReviewCorrectionRequest request) {
        return correctionService.reject(ActorContextHolder.current(), id, request);
    }
}