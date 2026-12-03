package com.factory.central.recipe.web;

import com.factory.central.access.ActorContextHolder;
import com.factory.central.recipe.service.RecipeService;
import com.factory.central.recipe.web.dto.RecipeDtos;
import com.factory.central.recipe.web.dto.RecipeDtos.RecipePhaseResponse;
import com.factory.central.recipe.web.dto.RecipeDtos.RecipeResponse;
import com.factory.central.recipe.web.dto.RecipeDtos.RecipeVersionDetailResponse;
import com.factory.central.recipe.web.dto.RecipeDtos.RecipeVersionSummaryResponse;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/recipes")
public class RecipeController {

    private final RecipeService recipeService;

    public RecipeController(RecipeService recipeService) {
        this.recipeService = recipeService;
    }

    @GetMapping
    public List<RecipeResponse> listRecipes(
            @RequestParam(required = false) String siteId, @RequestParam(required = false) String lineId) {
        return recipeService.listRecipes(siteId, lineId);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public RecipeResponse createRecipe(@Valid @RequestBody RecipeDtos.RecipeCreateRequest request) {
        return recipeService.createRecipe(request, ActorContextHolder.current().actorId());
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
            @PathVariable UUID recipeId, @Valid @RequestBody RecipeDtos.RecipeVersionCreateRequest request) {
        return recipeService.createVersion(recipeId, request, ActorContextHolder.current().actorId());
    }

    @GetMapping("/versions/{versionId}")
    public RecipeVersionDetailResponse getVersion(@PathVariable UUID versionId) {
        return recipeService.getVersion(versionId);
    }

    @PutMapping("/versions/{versionId}")
    public RecipeVersionDetailResponse updateVersion(
            @PathVariable UUID versionId, @Valid @RequestBody RecipeDtos.RecipeVersionUpdateRequest request) {
        return recipeService.updateVersion(versionId, request);
    }

    @PostMapping("/versions/{versionId}/approve")
    public RecipeVersionDetailResponse approveVersion(@PathVariable UUID versionId) {
        return recipeService.approveVersion(versionId, ActorContextHolder.current().actorId());
    }

    @PostMapping("/versions/{versionId}/archive")
    public RecipeVersionDetailResponse archiveVersion(@PathVariable UUID versionId) {
        return recipeService.archiveVersion(versionId);
    }

    @GetMapping("/versions/{versionId}/phases")
    public List<RecipePhaseResponse> listPhases(@PathVariable UUID versionId) {
        return recipeService.listPhases(versionId);
    }

    @PostMapping("/versions/{versionId}/phases")
    @ResponseStatus(HttpStatus.CREATED)
    public RecipePhaseResponse addPhase(
            @PathVariable UUID versionId, @Valid @RequestBody RecipeDtos.RecipePhaseRequest request) {
        return recipeService.addPhase(versionId, request);
    }

    @PutMapping("/versions/{versionId}/phases")
    public List<RecipePhaseResponse> replacePhases(
            @PathVariable UUID versionId, @Valid @RequestBody RecipeDtos.RecipePhaseReplaceRequest request) {
        return recipeService.replacePhases(versionId, request);
    }

    @PutMapping("/versions/{versionId}/phases/{phaseId}")
    public RecipePhaseResponse updatePhase(
            @PathVariable UUID versionId,
            @PathVariable UUID phaseId,
            @Valid @RequestBody RecipeDtos.RecipePhaseRequest request) {
        return recipeService.updatePhase(versionId, phaseId, request);
    }

    @DeleteMapping("/versions/{versionId}/phases/{phaseId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deletePhase(@PathVariable UUID versionId, @PathVariable UUID phaseId) {
        recipeService.deletePhase(versionId, phaseId);
    }
}