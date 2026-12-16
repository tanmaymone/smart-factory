package com.factory.central.report.web;

import com.factory.central.access.ActorContextHolder;
import com.factory.central.report.service.SiteBrandingService;
import com.factory.central.report.web.dto.ReportWebDtos.SiteBrandingLogoResponse;
import com.factory.central.report.web.dto.ReportWebDtos.SiteBrandingResponse;
import com.factory.central.report.web.dto.ReportWebDtos.SiteBrandingUpdateRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/report/branding")
public class SiteBrandingController {

    private final SiteBrandingService service;

    public SiteBrandingController(SiteBrandingService service) {
        this.service = service;
    }

    @GetMapping
    public SiteBrandingResponse get(@RequestParam String siteId) {
        return service.get(siteId);
    }

    @PutMapping("/{siteId}")
    public SiteBrandingResponse update(
            @PathVariable String siteId,
            @Valid @RequestBody SiteBrandingUpdateRequest request) {
        return service.update(siteId, request, ActorContextHolder.current().actorId());
    }

    @PostMapping("/{siteId}/logo")
    public SiteBrandingLogoResponse uploadLogo(
            @PathVariable String siteId,
            MultipartFile file) {
        return service.uploadLogo(siteId, file, ActorContextHolder.current().actorId());
    }

    @DeleteMapping("/{siteId}/logo")
    public ResponseEntity<Void> deleteLogo(@PathVariable String siteId) {
        service.deleteLogo(siteId, ActorContextHolder.current().actorId());
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/{siteId}/logo")
    public ResponseEntity<byte[]> logo(@PathVariable String siteId) {
        return service.logoBytes(siteId)
                .map(bytes -> ResponseEntity.ok()
                        .header(HttpHeaders.CACHE_CONTROL, "private, no-store")
                        .header(HttpHeaders.CONTENT_TYPE, service.logoContentType(siteId).orElse(MediaType.IMAGE_PNG_VALUE))
                        .header("X-Content-Type-Options", "nosniff")
                        .body(bytes))
                .orElse(ResponseEntity.notFound().build());
    }
}