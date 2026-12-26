package com.factory.central.recipe.web;

import com.factory.central.access.ActorContextHolder;
import com.factory.central.recipe.service.RecipeService;
import com.factory.central.recipe.signal.LineSignalEngine;
import com.factory.central.recipe.web.dto.RecipeDtos;
import com.factory.central.recipe.web.dto.RecipeDtos.ExecutionLogPage;
import com.factory.central.recipe.web.dto.RecipeDtos.LiveSignalsResponse;
import com.factory.central.recipe.web.dto.RecipeDtos.LiveToggleResponse;
import com.factory.central.recipe.web.dto.RecipeDtos.RecipeResponse;
import com.factory.central.recipe.web.dto.RecipeDtos.RecipeVersionDetailResponse;
import com.factory.central.recipe.web.dto.RecipeDtos.RecipeVersionSummaryResponse;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/recipes")
public class RecipeController {

    private final RecipeService recipeService;
    private final LineSignalEngine lineSignalEngine;

    public RecipeController(RecipeService recipeService, LineSignalEngine lineSignalEngine) {
        this.recipeService = recipeService;
        this.lineSignalEngine = lineSignalEngine;
    }

    @GetMapping
    public List<RecipeResponse> listRecipes(@RequestParam String siteId, @RequestParam String lineId) {
        return recipeService.listRecipes(siteId, lineId);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public RecipeResponse createRecipe(@Valid @RequestBody RecipeDtos.RecipeCreateRequest request) {
        return recipeService.createRecipe(request, ActorContextHolder.current().actorId());
    }

    @GetMapping("/signals/live")
    public LiveSignalsResponse liveSignals(@RequestParam String siteId, @RequestParam String lineId) {
        return lineSignalEngine.getLiveSignals(siteId, lineId);
    }

    @GetMapping("/{recipeId}")
    public RecipeResponse getRecipe(@PathVariable UUID recipeId) {
        return recipeService.getRecipe(recipeId);
    }

    @PutMapping("/{recipeId}")
    public RecipeResponse updateRecipe(
            @PathVariable UUID recipeId, @Valid @RequestBody RecipeDtos.RecipeUpdateRequest request) {
        return recipeService.updateRecipe(recipeId, request);
    }

    @GetMapping("/{recipeId}/versions")
    public List<RecipeVersionSummaryResponse> listVersions(@PathVariable UUID recipeId) {
        return recipeService.listVersions(recipeId);
    }

    @PostMapping("/{recipeId}/versions")
    @ResponseStatus(HttpStatus.CREATED)
    public RecipeVersionDetailResponse createVersion(
            @PathVariable UUID recipeId, @RequestBody(required = false) RecipeDtos.RecipeVersionCreateRequest request) {
        return recipeService.createVersion(
                recipeId,
                request == null ? new RecipeDtos.RecipeVersionCreateRequest(null) : request,
                ActorContextHolder.current().actorId());
    }

    @GetMapping("/versions/{versionId}")
    public RecipeVersionDetailResponse getVersion(@PathVariable UUID versionId) {
        return recipeService.getVersion(versionId);
    }

    @PutMapping("/versions/{versionId}")
    public RecipeVersionDetailResponse updateVersion(
            @PathVariable UUID versionId, @RequestBody RecipeDtos.RecipeVersionUpdateRequest request) {
        return recipeService.updateVersion(versionId, request);
    }

    @PostMapping("/versions/{versionId}/approve")
    public RecipeVersionDetailResponse approveVersion(@PathVariable UUID versionId) {
        return recipeService.approveVersion(versionId, ActorContextHolder.current().actorId());
    }

    @PostMapping("/versions/{versionId}/archive")
    public RecipeVersionDetailResponse archiveVersion(@PathVariable UUID versionId) {
        return recipeService.archiveVersion(versionId, ActorContextHolder.current().actorId());
    }

    @PutMapping("/{recipeId}/live")
    public LiveToggleResponse toggleLive(
            @PathVariable UUID recipeId, @Valid @RequestBody RecipeDtos.LiveToggleRequest request) {
        return recipeService.toggleLive(recipeId, Boolean.TRUE.equals(request.live()), ActorContextHolder.current().actorId());
    }

    @GetMapping("/{recipeId}/executions")
    public ExecutionLogPage executions(
            @PathVariable UUID recipeId,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size,
            @RequestParam(required = false) String outcome) {
        return recipeService.listExecutions(recipeId, page, size, outcome);
    }
}
