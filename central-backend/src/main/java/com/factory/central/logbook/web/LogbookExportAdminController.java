package com.factory.central.logbook.web;

import com.factory.central.exportgate.ExportConcurrencyGate;
import com.factory.central.exportgate.ExportPermit;
import com.factory.central.logbook.service.LogbookExportService;
import com.factory.central.logbook.service.LogbookWindowValidator;
import com.factory.central.logbook.web.dto.LogbookMonitorDtos.LogbookExportCountResponse;
import com.factory.central.logbook.web.dto.LogbookMonitorDtos.ValidatedScope;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Instant;
import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/logbook/admin/readings")
public class LogbookExportAdminController {

    private final LogbookWindowValidator windowValidator;
    private final LogbookExportService exportService;
    private final ExportConcurrencyGate exportGate;

    public LogbookExportAdminController(
            LogbookWindowValidator windowValidator,
            LogbookExportService exportService,
            ExportConcurrencyGate exportGate) {
        this.windowValidator = windowValidator;
        this.exportService = exportService;
        this.exportGate = exportGate;
    }

    @GetMapping("/export/count")
    public LogbookExportCountResponse exportCount(
            @RequestParam String siteId,
            @RequestParam(required = false) String lineId,
            @RequestParam(required = false) Instant from,
            @RequestParam(required = false) Instant to) {
        ValidatedScope scope = windowValidator.validateForExport(siteId, lineId, from, to);
        try (ExportPermit ignored = exportGate.acquireOrThrow()) {
            return exportService.countExport(scope);
        }
    }

    @GetMapping(value = "/export", produces = "text/csv; charset=utf-8")
    public void export(
            @RequestParam String siteId,
            @RequestParam(required = false) String lineId,
            @RequestParam(required = false) Instant from,
            @RequestParam(required = false) Instant to,
            HttpServletResponse response)
            throws IOException {
        ValidatedScope scope = windowValidator.validateForExport(siteId, lineId, from, to);
        try (ExportPermit ignored = exportGate.acquireOrThrow()) {
            String filename = LogbookExportService.exportFilename(scope.siteId(), scope.lineId());
            response.setContentType("text/csv; charset=utf-8");
            response.setHeader(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"");
            response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
            response.setHeader("X-Content-Type-Options", "nosniff");
            exportService.streamExport(scope, response.getOutputStream());
            response.flushBuffer();
        }
    }
}