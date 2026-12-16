package com.factory.central.report.web;

import com.factory.central.access.ActorContextHolder;
import com.factory.central.report.service.ReportFormatService;
import com.factory.central.report.web.dto.ReportWebDtos.FormatVersionSummaryResponse;
import com.factory.central.report.web.dto.ReportWebDtos.ReportDraftCreateRequest;
import com.factory.central.report.web.dto.ReportWebDtos.ReportDraftUpdateRequest;
import com.factory.central.report.web.dto.ReportWebDtos.ReportPublishRequest;
import com.factory.central.report.web.dto.ReportWebDtos.ReportVersionResponse;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/report/formats")
public class ReportFormatController {

    private final ReportFormatService service;

    public ReportFormatController(ReportFormatService service) {
        this.service = service;
    }

    @GetMapping
    public List<FormatVersionSummaryResponse> list(
            @RequestParam String siteId, @RequestParam String lineId, @RequestParam UUID areaId) {
        return service.listSummaries(siteId, lineId, areaId);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ReportVersionResponse create(
            @Valid @RequestBody ReportDraftCreateRequest request) {
        return service.createDraft(request, ActorContextHolder.current().actorId());
    }

    @GetMapping("/{formatId}/versions/{versionId}")
    public ReportVersionResponse get(@PathVariable UUID formatId, @PathVariable UUID versionId) {
        return service.getVersion(formatId, versionId);
    }

    @PutMapping("/{formatId}/versions/{versionId}")
    public ReportVersionResponse update(
            @PathVariable UUID formatId,
            @PathVariable UUID versionId,
            @Valid @RequestBody ReportDraftUpdateRequest request) {
        return service.updateDraft(formatId, versionId, request);
    }

    @DeleteMapping("/{formatId}/versions/{versionId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID formatId, @PathVariable UUID versionId) {
        service.deleteDraft(formatId, versionId);
    }

    @PostMapping("/{formatId}/versions/{versionId}/publish")
    public ReportVersionResponse publish(
            @PathVariable UUID formatId,
            @PathVariable UUID versionId,
            @Valid @RequestBody ReportPublishRequest request) {
        return service.publish(formatId, versionId, request, ActorContextHolder.current().actorId());
    }

    @PostMapping("/{formatId}/versions/{versionId}/draft-from")
    @ResponseStatus(HttpStatus.CREATED)
    public ReportVersionResponse draftFrom(@PathVariable UUID formatId, @PathVariable UUID versionId) {
        return service.createDraftFrom(formatId, versionId, ActorContextHolder.current().actorId());
    }
}