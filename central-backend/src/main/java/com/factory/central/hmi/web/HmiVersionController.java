package com.factory.central.hmi.web;

import com.factory.central.access.ActorContextHolder;
import com.factory.central.hmi.service.HmiScreenService;
import com.factory.central.hmi.web.dto.HmiDtos;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/hmi/screens/{screenId}/versions")
public class HmiVersionController {

    private final HmiScreenService screenService;

    public HmiVersionController(HmiScreenService screenService) {
        this.screenService = screenService;
    }

    @GetMapping
    public List<HmiDtos.HmiVersionResponse> listVersions(@PathVariable UUID screenId) {
        return screenService.listVersions(screenId);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public HmiDtos.HmiVersionResponse createDraft(
            @PathVariable UUID screenId, @RequestBody(required = false) @Valid HmiDtos.HmiDraftCreateRequest request) {
        return screenService.createDraft(screenId, request, ActorContextHolder.current().actorId());
    }

    @GetMapping("/{versionId}")
    public HmiDtos.HmiVersionResponse getVersion(@PathVariable UUID screenId, @PathVariable UUID versionId) {
        return screenService.getVersion(screenId, versionId);
    }

    @PutMapping("/{versionId}")
    public HmiDtos.HmiVersionResponse updateDraft(
            @PathVariable UUID screenId,
            @PathVariable UUID versionId,
            @Valid @RequestBody HmiDtos.HmiDraftUpdateRequest request) {
        return screenService.updateDraft(screenId, versionId, request);
    }

    @DeleteMapping("/{versionId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteVersion(@PathVariable UUID screenId, @PathVariable UUID versionId) {
        screenService.deleteVersion(screenId, versionId);
    }

    @PostMapping("/{versionId}/publish")
    public HmiDtos.HmiVersionResponse publish(
            @PathVariable UUID screenId,
            @PathVariable UUID versionId,
            @Valid @RequestBody HmiDtos.HmiPublishRequest request) {
        return screenService.publish(screenId, versionId, request, ActorContextHolder.current().actorId());
    }

    @PostMapping("/{versionId}/fork")
    @ResponseStatus(HttpStatus.CREATED)
    public HmiDtos.HmiVersionResponse forkDraft(
            @PathVariable UUID screenId, @PathVariable UUID versionId) {
        return screenService.forkDraftFromVersion(
                screenId, versionId, ActorContextHolder.current().actorId());
    }

    @PostMapping("/{versionId}/republish")
    public HmiDtos.HmiVersionResponse republishArchived(
            @PathVariable UUID screenId, @PathVariable UUID versionId) {
        return screenService.republishArchived(
                screenId, versionId, ActorContextHolder.current().actorId());
    }
}