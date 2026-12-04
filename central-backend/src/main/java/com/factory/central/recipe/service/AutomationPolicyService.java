package com.factory.central.recipe.service;

import com.factory.central.recipe.RecipeProperties;
import com.factory.central.recipe.domain.LineAutomationPolicy;
import com.factory.central.recipe.domain.RecipeErrorCode;
import com.factory.central.recipe.domain.RecipeException;
import com.factory.central.recipe.persistence.LineAutomationPolicyJdbcRepository;
import com.factory.central.recipe.web.dto.AutomationDtos.LineAutomationPolicyRequest;
import com.factory.central.recipe.web.dto.AutomationDtos.LineAutomationPolicyResponse;
import com.factory.central.registry.RegistryScopeLookup;
import java.time.Clock;
import java.time.Instant;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AutomationPolicyService {

    private final LineAutomationPolicyJdbcRepository repository;
    private final RegistryScopeLookup scopeLookup;
    private final RecipeProperties properties;
    private final Clock clock;

    public AutomationPolicyService(
            LineAutomationPolicyJdbcRepository repository,
            RegistryScopeLookup scopeLookup,
            RecipeProperties properties,
            Clock clock) {
        this.repository = repository;
        this.scopeLookup = scopeLookup;
        this.properties = properties;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public LineAutomationPolicyResponse get(String siteId, String lineId) {
        assertLine(siteId, lineId);
        LineAutomationPolicy policy =
                repository.find(siteId, lineId).orElse(new LineAutomationPolicy(siteId, lineId, false, "system", null));
        return toResponse(policy);
    }

    @Transactional
    public LineAutomationPolicyResponse upsert(String siteId, String lineId, LineAutomationPolicyRequest request, String actorId) {
        assertLine(siteId, lineId);
        Instant now = clock.instant();
        LineAutomationPolicy policy = new LineAutomationPolicy(siteId, lineId, request.autoCommandEnabled(), actorId, now);
        repository.upsert(policy);
        return toResponse(policy);
    }

    @Transactional(readOnly = true)
    public boolean isLineAutoEnabled(String siteId, String lineId) {
        return repository.find(siteId, lineId).map(LineAutomationPolicy::autoCommandEnabled).orElse(false);
    }

    private LineAutomationPolicyResponse toResponse(LineAutomationPolicy policy) {
        return new LineAutomationPolicyResponse(
                policy.siteId(),
                policy.lineId(),
                properties.isAutoCommandEnabled(),
                policy.autoCommandEnabled(),
                policy.updatedBy(),
                policy.updatedAt());
    }

    private void assertLine(String siteId, String lineId) {
        if (scopeLookup.findLine(siteId, lineId).isEmpty()) {
            throw new RecipeException(RecipeErrorCode.LINE_NOT_FOUND, "Line not found", HttpStatus.NOT_FOUND);
        }
    }
}