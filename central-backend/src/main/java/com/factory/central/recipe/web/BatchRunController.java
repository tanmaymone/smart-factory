package com.factory.central.recipe.web;

import com.factory.central.access.ActorContextHolder;
import com.factory.central.recipe.domain.RecipeErrorCode;
import com.factory.central.recipe.domain.RecipeErrorResponse;
import com.factory.central.recipe.domain.RecipeException;
import com.factory.central.recipe.service.BatchRunService;
import com.factory.central.recipe.signal.BatchSignalEngine;
import com.factory.central.recipe.web.dto.BatchSignalDtos.BatchLiveSignalsResponse;
import com.factory.central.recipe.web.dto.BatchRunDtos;
import com.factory.central.recipe.web.dto.BatchRunDtos.BatchPhaseHistoryResponse;
import com.factory.central.recipe.web.dto.BatchRunDtos.BatchRunPageResponse;
import com.factory.central.recipe.web.dto.BatchRunDtos.BatchRunResponse;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/batches")
public class BatchRunController {

    private final BatchRunService batchRunService;
    private final BatchSignalEngine batchSignalEngine;

    public BatchRunController(BatchRunService batchRunService, BatchSignalEngine batchSignalEngine) {
        this.batchRunService = batchRunService;
        this.batchSignalEngine = batchSignalEngine;
    }

    @GetMapping
    public BatchRunPageResponse list(
            @RequestParam(required = false) String siteId,
            @RequestParam(required = false) String lineId,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) UUID recipeVersionId,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size) {
        return batchRunService.list(siteId, lineId, status, recipeVersionId, page, size);
    }

    @GetMapping("/{batchId}")
    public BatchRunResponse get(@PathVariable UUID batchId) {
        return batchRunService.get(batchId);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public BatchRunResponse create(@Valid @RequestBody BatchRunDtos.BatchCreateRequest request) {
        return batchRunService.create(request, ActorContextHolder.current().actorId());
    }

    @PostMapping("/{batchId}/start")
    public BatchRunResponse start(@PathVariable UUID batchId) {
        return batchRunService.start(batchId, ActorContextHolder.current().actorId());
    }

    @PostMapping("/{batchId}/pause")
    public BatchRunResponse pause(
            @PathVariable UUID batchId, @RequestBody(required = false) BatchRunDtos.BatchLifecycleNoteRequest request) {
        return batchRunService.pause(batchId, request == null ? new BatchRunDtos.BatchLifecycleNoteRequest(null) : request);
    }

    @PostMapping("/{batchId}/resume")
    public BatchRunResponse resume(
            @PathVariable UUID batchId, @RequestBody(required = false) BatchRunDtos.BatchLifecycleNoteRequest request) {
        return batchRunService.resume(batchId, request == null ? new BatchRunDtos.BatchLifecycleNoteRequest(null) : request);
    }

    @PostMapping("/{batchId}/complete")
    public BatchRunResponse complete(
            @PathVariable UUID batchId, @RequestBody(required = false) BatchRunDtos.BatchCompleteRequest request) {
        return batchRunService.complete(
                batchId, request == null ? new BatchRunDtos.BatchCompleteRequest(null, null) : request, ActorContextHolder.current().actorId());
    }

    @PostMapping("/{batchId}/abort")
    public BatchRunResponse abort(
            @PathVariable UUID batchId, @RequestBody(required = false) BatchRunDtos.BatchLifecycleNoteRequest request) {
        return batchRunService.abort(batchId, request == null ? new BatchRunDtos.BatchLifecycleNoteRequest(null) : request);
    }

    @PostMapping("/{batchId}/phases/transition")
    public BatchRunResponse transition(
            @PathVariable UUID batchId, @Valid @RequestBody BatchRunDtos.BatchPhaseTransitionRequest request) {
        return batchRunService.transitionPhase(batchId, request, ActorContextHolder.current().actorId());
    }

    @GetMapping("/{batchId}/phase-history")
    public List<BatchPhaseHistoryResponse> phaseHistory(@PathVariable UUID batchId) {
        return batchRunService.phaseHistory(batchId);
    }

    @GetMapping("/{batchId}/signals/live")
    public BatchLiveSignalsResponse liveSignals(
            @PathVariable UUID batchId, @RequestParam(required = false) String tagCode) {
        if (tagCode != null && tagCode.isBlank()) {
            throw new RecipeException(
                    RecipeErrorCode.INVALID_PARAMETER,
                    "Invalid tagCode",
                    HttpStatus.BAD_REQUEST,
                    List.of(new RecipeErrorResponse.FieldErrorDetail("tagCode", "must not be blank")));
        }
        String filter = tagCode == null ? null : tagCode.trim();
        return batchSignalEngine.getLiveSignals(batchId, filter);
    }
}