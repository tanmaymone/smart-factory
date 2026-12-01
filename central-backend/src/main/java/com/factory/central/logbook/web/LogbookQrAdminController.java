package com.factory.central.logbook.web;

import com.factory.central.logbook.service.LogbookQrService;
import com.factory.central.logbook.service.LogbookQrService.QrTarget;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/logbook/admin/qr")
public class LogbookQrAdminController {

    private final LogbookQrService qrService;

    public LogbookQrAdminController(LogbookQrService qrService) {
        this.qrService = qrService;
    }

    @GetMapping(value = "/{equipmentUuid}.png", produces = MediaType.IMAGE_PNG_VALUE)
    public ResponseEntity<byte[]> equipmentQrPng(@PathVariable UUID equipmentUuid) {
        QrTarget target = qrService.loadEquipmentQrTarget(equipmentUuid);
        byte[] png = qrService.renderPng(target.qrUrl());
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, inlineDisposition(LogbookQrService.equipmentPngFilename(target.businessId())))
                .header(HttpHeaders.CACHE_CONTROL, "private, max-age=300, no-transform")
                .header("X-Content-Type-Options", "nosniff")
                .contentType(MediaType.IMAGE_PNG)
                .body(png);
    }

    @GetMapping(value = "/batch", produces = "application/zip")
    public void batchZip(
            @RequestParam(required = false) String siteId,
            @RequestParam(required = false) String lineId,
            @RequestParam(required = false) String area,
            HttpServletResponse response)
            throws IOException {
        List<QrTarget> targets = qrService.loadBatchQrTargets(siteId, lineId, area);
        String filename = LogbookQrService.batchZipFilename(siteId, lineId, area);
        response.setContentType("application/zip");
        response.setHeader(HttpHeaders.CONTENT_DISPOSITION, attachmentDisposition(filename));
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        response.setHeader("X-Content-Type-Options", "nosniff");
        qrService.writeBatchZip(targets, response.getOutputStream());
        response.flushBuffer();
    }

    private static String inlineDisposition(String filename) {
        return "inline; filename=\"" + filename + "\"";
    }

    private static String attachmentDisposition(String filename) {
        return "attachment; filename=\"" + filename + "\"";
    }
}