package com.factory.central.recipe.web;

import com.factory.central.recipe.persistence.RecipeRuleExecutionLogJdbcRepository;
import com.factory.central.recipe.persistence.RecipeRuleJdbcRepository;
import com.factory.central.recipe.service.BatchAutomationService;
import com.factory.central.recipe.service.RecipeProposalService;
import com.factory.central.command.read.RecipeCommandAuditReadPort;
import com.factory.central.command.read.RecipeCommandAuditReadPort.CommandStatusSnapshot;
import com.factory.central.recipe.web.dto.AutomationDtos.AutoControlReadinessResponse;
import com.factory.central.recipe.web.dto.AutomationDtos.BatchAutomationStatusResponse;
import com.factory.central.recipe.web.dto.AutomationDtos.BatchAutomationToggleRequest;
import com.factory.central.recipe.web.dto.RuleExecutionDtos.ProposalRejectRequest;
import com.factory.central.recipe.web.dto.RuleExecutionDtos.RecipeCommandProposalResponse;
import com.factory.central.recipe.web.dto.RuleExecutionDtos.RecipeRuleExecutionLogPageResponse;
import com.factory.central.recipe.web.dto.RuleExecutionDtos.RecipeRuleExecutionLogResponse;
import com.factory.central.access.ActorContextHolder;
import com.factory.central.recipe.domain.RecipeRule;
import com.factory.central.recipe.domain.RecipeRuleExecutionLog;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/batches/{batchId}")
public class BatchAutomationController {

    private final BatchAutomationService automationService;
    private final RecipeProposalService proposalService;
    private final RecipeRuleExecutionLogJdbcRepository executionLogRepository;
    private final RecipeRuleJdbcRepository ruleRepository;
    private final RecipeCommandAuditReadPort commandAuditRead;

    public BatchAutomationController(
            BatchAutomationService automationService,
            RecipeProposalService proposalService,
            RecipeRuleExecutionLogJdbcRepository executionLogRepository,
            RecipeRuleJdbcRepository ruleRepository,
            RecipeCommandAuditReadPort commandAuditRead) {
        this.automationService = automationService;
        this.proposalService = proposalService;
        this.executionLogRepository = executionLogRepository;
        this.ruleRepository = ruleRepository;
        this.commandAuditRead = commandAuditRead;
    }

    @GetMapping("/automation")
    public BatchAutomationStatusResponse automation(@PathVariable UUID batchId) {
        return automationService.status(batchId);
    }

    @GetMapping("/automation-readiness")
    public AutoControlReadinessResponse automationReadiness(@PathVariable UUID batchId) {
        return automationService.readiness(batchId);
    }

    @PutMapping("/automation")
    public BatchAutomationStatusResponse updateAutomation(
            @PathVariable UUID batchId, @Valid @RequestBody BatchAutomationToggleRequest request) {
        return automationService.update(batchId, request);
    }

    @GetMapping("/proposals")
    public List<RecipeCommandProposalResponse> listProposals(
            @PathVariable UUID batchId, @RequestParam(required = false) String status) {
        return proposalService.listProposals(batchId, status);
    }

    @GetMapping("/proposals/{proposalId}")
    public RecipeCommandProposalResponse getProposal(@PathVariable UUID batchId, @PathVariable UUID proposalId) {
        return proposalService.getProposal(batchId, proposalId);
    }

    @PostMapping("/proposals/{proposalId}/reject")
    public RecipeCommandProposalResponse reject(
            @PathVariable UUID batchId,
            @PathVariable UUID proposalId,
            @Valid @RequestBody ProposalRejectRequest request) {
        return proposalService.reject(batchId, proposalId, ActorContextHolder.current().actorId(), request.reviewNote());
    }

    @GetMapping("/rule-executions")
    public RecipeRuleExecutionLogPageResponse executions(
            @PathVariable UUID batchId,
            @RequestParam(required = false) UUID ruleId,
            @RequestParam(required = false) String outcome,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size) {
        long total = executionLogRepository.countByBatch(batchId, ruleId, outcome);
        List<RecipeRuleExecutionLog> logs = executionLogRepository.listByBatch(batchId, ruleId, outcome, page, size);
        List<UUID> commandIds = logs.stream()
                .map(RecipeRuleExecutionLog::commandId)
                .filter(id -> id != null)
                .distinct()
                .toList();
        var statuses = commandAuditRead.findStatusesByCommandIds(commandIds);
        List<RecipeRuleExecutionLogResponse> items = logs.stream()
                .map(log -> toResponse(log, statuses))
                .toList();
        int totalPages = size == 0 ? 0 : (int) Math.ceil((double) total / size);
        return new RecipeRuleExecutionLogPageResponse(items, page, size, total, totalPages);
    }

    private RecipeRuleExecutionLogResponse toResponse(
            RecipeRuleExecutionLog log, java.util.Map<UUID, CommandStatusSnapshot> statuses) {
        String ruleKey =
                ruleRepository.findById(log.recipeRuleId()).map(RecipeRule::ruleKey).orElse(null);
        CommandStatusSnapshot snap = log.commandId() == null ? null : statuses.get(log.commandId());
        return new RecipeRuleExecutionLogResponse(
                log.id(),
                log.batchRunId(),
                log.recipeRuleId(),
                ruleKey,
                log.phaseId(),
                log.triggeredAt(),
                log.inputVector(),
                log.executionMode(),
                log.outcome(),
                log.detail(),
                log.commandId(),
                log.proposalId(),
                snap == null ? null : snap.status(),
                snap == null ? null : snap.rejectionReason());
    }
}