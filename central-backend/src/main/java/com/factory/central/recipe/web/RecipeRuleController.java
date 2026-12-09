package com.factory.central.recipe.web;

import com.factory.central.access.ActorContextHolder;
import com.factory.central.recipe.service.RecipeRulePromoteService;
import com.factory.central.recipe.service.RecipeRuleService;
import com.factory.central.recipe.web.dto.RulePromoteDtos.RulePromoteRequest;
import com.factory.central.recipe.web.dto.RulePromoteDtos.RulePromoteResponse;
import com.factory.central.recipe.web.dto.RecipeRuleDtos.RecipeRuleRequest;
import com.factory.central.recipe.web.dto.RecipeRuleDtos.RecipeRuleResponse;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/recipes/versions/{versionId}/rules")
public class RecipeRuleController {

    private final RecipeRuleService ruleService;
    private final RecipeRulePromoteService promoteService;

    public RecipeRuleController(RecipeRuleService ruleService, RecipeRulePromoteService promoteService) {
        this.ruleService = ruleService;
        this.promoteService = promoteService;
    }

    @GetMapping
    public List<RecipeRuleResponse> list(@PathVariable UUID versionId) {
        return ruleService.listRules(versionId);
    }

    @GetMapping("/{ruleId}")
    public RecipeRuleResponse get(@PathVariable UUID versionId, @PathVariable UUID ruleId) {
        return ruleService.getRule(versionId, ruleId);
    }

    @PostMapping
    public ResponseEntity<RecipeRuleResponse> create(
            @PathVariable UUID versionId,
            @Valid @RequestBody RecipeRuleRequest request) {
        RecipeRuleResponse created = ruleService.createRule(versionId, request);
        return ResponseEntity.created(URI.create("/api/recipes/versions/" + versionId + "/rules/" + created.id()))
                .body(created);
    }

    @PutMapping("/{ruleId}")
    public RecipeRuleResponse update(
            @PathVariable UUID versionId,
            @PathVariable UUID ruleId,
            @Valid @RequestBody RecipeRuleRequest request) {
        return ruleService.updateRule(versionId, ruleId, request);
    }

    @DeleteMapping("/{ruleId}")
    public ResponseEntity<Void> delete(@PathVariable UUID versionId, @PathVariable UUID ruleId) {
        ruleService.deleteRule(versionId, ruleId);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{ruleId}/promote")
    public RulePromoteResponse promote(
            @PathVariable UUID versionId,
            @PathVariable UUID ruleId,
            @Valid @RequestBody RulePromoteRequest request) {
        return promoteService.promote(versionId, ruleId, request, ActorContextHolder.current().actorId());
    }
}