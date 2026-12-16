package com.factory.central.hmi.web;

import com.factory.central.hmi.service.HmiBackgroundService;
import com.factory.central.hmi.storage.HmiObjectStorage;
import com.factory.central.hmi.web.dto.HmiDtos;
import java.io.InputStream;
import java.util.UUID;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/hmi/screens/{screenId}/versions/{versionId}/background")
public class HmiBackgroundController {

    private final HmiBackgroundService backgroundService;

    public HmiBackgroundController(HmiBackgroundService backgroundService) {
        this.backgroundService = backgroundService;
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public HmiDtos.HmiBackgroundResponse upload(
            @PathVariable UUID screenId,
            @PathVariable UUID versionId,
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "expectedRevision", required = false) Integer expectedRevision) {
        return backgroundService.upload(screenId, versionId, expectedRevision, file);
    }

    @DeleteMapping
    public HmiDtos.HmiBackgroundRemoveResponse remove(
            @PathVariable UUID screenId,
            @PathVariable UUID versionId,
            @RequestParam(value = "expectedRevision", required = false) Integer expectedRevision) {
        return backgroundService.remove(screenId, versionId, expectedRevision);
    }

    @GetMapping
    public ResponseEntity<InputStreamResource> download(@PathVariable UUID screenId, @PathVariable UUID versionId) {
        HmiObjectStorage.StoredObject stored = backgroundService.openBackground(screenId, versionId);
        InputStream stream = stored.stream();
        MediaType type = MediaType.parseMediaType(stored.contentType());
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(type);
        if (stored.contentLength() >= 0) {
            headers.setContentLength(stored.contentLength());
        }
        return ResponseEntity.ok().headers(headers).body(new InputStreamResource(stream));
    }
}