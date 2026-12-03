package com.factory.central.recipe.web;

import com.factory.central.access.ActorContextHolder;
import com.factory.central.recipe.service.ProcessContextService;
import com.factory.central.recipe.service.TagSemanticsBulkService;
import com.factory.central.recipe.web.dto.ProcessContextDtos;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.io.IOException;
import java.util.List;
import java.util.UUID;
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

@RestController
@RequestMapping("/api/recipes/context")
public class ProcessContextController {

    private final ProcessContextService contextService;
    private final TagSemanticsBulkService bulkService;
    private final ObjectMapper objectMapper;

    public ProcessContextController(
            ProcessContextService contextService, TagSemanticsBulkService bulkService, ObjectMapper objectMapper) {
        this.contextService = contextService;
        this.bulkService = bulkService;
        this.objectMapper = objectMapper;
    }

    @GetMapping("/lines/{siteId}/{lineId}")
    public ProcessContextDtos.LineProcessProfileResponse getProfile(
            @PathVariable String siteId, @PathVariable String lineId) {
        return contextService.getProfile(siteId, lineId);
    }

    @PutMapping("/lines/{siteId}/{lineId}")
    public ProcessContextDtos.LineProcessProfileResponse upsertProfile(
            @PathVariable String siteId,
            @PathVariable String lineId,
            @Valid @RequestBody ProcessContextDtos.LineProcessProfileUpsertRequest request) {
        return contextService.upsertProfile(siteId, lineId, request, ActorContextHolder.current().actorId());
    }

    @GetMapping("/tags")
    public List<ProcessContextDtos.TagProcessSemanticsResponse> listTags(
            @RequestParam String siteId, @RequestParam String lineId) {
        return contextService.listSemantics(siteId, lineId);
    }

    @GetMapping("/tags/{tagId}")
    public ProcessContextDtos.TagProcessSemanticsResponse getTag(@PathVariable UUID tagId) {
        return contextService.getSemantics(tagId);
    }

    @PutMapping("/tags/{tagId}")
    public ProcessContextDtos.TagProcessSemanticsResponse upsertTag(
            @PathVariable UUID tagId, @Valid @RequestBody ProcessContextDtos.TagProcessSemanticsUpsertRequest request) {
        return contextService.upsertSemantics(tagId, request, ActorContextHolder.current().actorId());
    }

    @DeleteMapping("/tags/{tagId}")
    public ResponseEntity<Void> deleteTag(@PathVariable UUID tagId) {
        contextService.deleteSemantics(tagId);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/tags/import")
    public ProcessContextDtos.TagSemanticsImportResponse importTags(
            @RequestParam String siteId,
            @RequestParam String lineId,
            @RequestBody byte[] body,
            HttpServletRequest request) throws IOException {
        bulkService.assertUploadSize(body.length);
        String actorId = ActorContextHolder.current().actorId();
        String contentType = request.getContentType();
        if (contentType != null && contentType.toLowerCase().contains("json")) {
            return bulkService.importJson(siteId, lineId, body, actorId);
        }
        if (body.length > 0 && (body[0] == '[' || body[0] == '{')) {
            return bulkService.importJson(siteId, lineId, body, actorId);
        }
        return bulkService.importCsv(siteId, lineId, body, actorId);
    }

    @GetMapping("/tags/export")
    public ResponseEntity<byte[]> exportTags(
            @RequestParam String siteId, @RequestParam String lineId, @RequestParam(defaultValue = "csv") String format)
            throws IOException {
        if ("json".equalsIgnoreCase(format)) {
            List<ProcessContextDtos.TagProcessSemanticsResponse> payload = bulkService.exportJson(siteId, lineId);
            return ResponseEntity.ok()
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(objectMapper.writeValueAsBytes(payload));
        }
        byte[] csv = bulkService.exportCsv(siteId, lineId);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"tag-semantics.csv\"")
                .contentType(new MediaType("text", "csv"))
                .body(csv);
    }
}