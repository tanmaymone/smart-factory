package com.factory.central.batchai.web;

import com.factory.central.access.ActorContextHolder;
import com.factory.central.batchai.service.BatchSuggestionQueryService;
import com.factory.central.batchai.service.BatchSuggestionService;
import com.factory.central.batchai.web.dto.BatchSuggestionDtos.AiBatchSuggestionPageResponse;
import com.factory.central.batchai.web.dto.BatchSuggestionDtos.AiBatchSuggestionResponse;
import com.factory.central.batchai.web.dto.BatchSuggestionDtos.DismissSuggestionRequest;
import com.factory.central.batchai.web.dto.BatchSuggestionDtos.GenerateSuggestionRequest;
import jakarta.validation.Valid;
import java.net.URI;
import java.time.Clock;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/batch-ai")
public class BatchSuggestionController {

    private final BatchSuggestionService suggestionService;
    private final BatchSuggestionQueryService queryService;
    private final Clock clock;

    public BatchSuggestionController(
            BatchSuggestionService suggestionService, BatchSuggestionQueryService queryService, Clock clock) {
        this.suggestionService = suggestionService;
        this.queryService = queryService;
        this.clock = clock;
    }

    @PostMapping("/batches/{batchId}/suggestions")
    public ResponseEntity<AiBatchSuggestionResponse> generate(
            @PathVariable UUID batchId, @Valid @RequestBody(required = false) GenerateSuggestionRequest request) {
        GenerateSuggestionRequest body = request == null ? new GenerateSuggestionRequest(null, null, null) : request;
        AiBatchSuggestionResponse created = suggestionService.generateSuggestion(batchId, body);
        return ResponseEntity.created(URI.create("/api/batch-ai/batches/" + batchId + "/suggestions/" + created.id()))
                .body(created);
    }

    @GetMapping("/batches/{batchId}/suggestions")
    public AiBatchSuggestionPageResponse list(
            @PathVariable UUID batchId,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return queryService.list(batchId, status, page, size);
    }

    @PostMapping("/suggestions/{suggestionId}/dismiss")
    public AiBatchSuggestionResponse dismiss(
            @PathVariable UUID suggestionId, @Valid @RequestBody DismissSuggestionRequest request) {
        return queryService.dismiss(
                suggestionId,
                request.reason(),
                request.reviewNote(),
                ActorContextHolder.current().actorId(),
                clock.instant());
    }
}