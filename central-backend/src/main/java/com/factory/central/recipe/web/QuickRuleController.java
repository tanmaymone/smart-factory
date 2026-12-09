package com.factory.central.recipe.web;

import com.factory.central.access.ActorContextHolder;
import com.factory.central.recipe.service.QuickRuleService;
import com.factory.central.recipe.web.dto.QuickRuleDtos.QuickRuleRequest;
import com.factory.central.recipe.web.dto.QuickRuleDtos.QuickRuleResponse;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/recipes/quick-rules")
public class QuickRuleController {

    private final QuickRuleService quickRuleService;

    public QuickRuleController(QuickRuleService quickRuleService) {
        this.quickRuleService = quickRuleService;
    }

    @PostMapping
    public ResponseEntity<QuickRuleResponse> create(@Valid @RequestBody QuickRuleRequest request) {
        QuickRuleResponse created = quickRuleService.create(request, ActorContextHolder.current().actorId());
        return ResponseEntity.ok(created);
    }
}