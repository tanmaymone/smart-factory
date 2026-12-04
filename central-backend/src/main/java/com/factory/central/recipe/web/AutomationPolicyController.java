package com.factory.central.recipe.web;

import com.factory.central.access.ActorContextHolder;
import com.factory.central.recipe.service.AutomationPolicyService;
import com.factory.central.recipe.web.dto.AutomationDtos.LineAutomationPolicyRequest;
import com.factory.central.recipe.web.dto.AutomationDtos.LineAutomationPolicyResponse;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/recipes/automation-policy")
public class AutomationPolicyController {

    private final AutomationPolicyService policyService;

    public AutomationPolicyController(AutomationPolicyService policyService) {
        this.policyService = policyService;
    }

    @GetMapping("/{siteId}/{lineId}")
    public LineAutomationPolicyResponse get(@PathVariable String siteId, @PathVariable String lineId) {
        return policyService.get(siteId, lineId);
    }

    @PutMapping("/{siteId}/{lineId}")
    public LineAutomationPolicyResponse update(
            @PathVariable String siteId,
            @PathVariable String lineId,
            @Valid @RequestBody LineAutomationPolicyRequest request) {
        return policyService.upsert(siteId, lineId, request, ActorContextHolder.current().actorId());
    }
}