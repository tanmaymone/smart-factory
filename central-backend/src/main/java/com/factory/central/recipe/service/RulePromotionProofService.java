package com.factory.central.recipe.service;

import com.factory.central.command.read.RecipeCommandAuditReadPort;
import com.factory.central.command.read.RecipeCommandAuditReadPort.CommandStatusSnapshot;
import com.factory.central.recipe.domain.RecipeCommandProposal;
import com.factory.central.recipe.domain.RecipeRule;
import com.factory.central.recipe.persistence.RecipeCommandProposalJdbcRepository;
import com.factory.central.recipe.persistence.RecipeJdbcRepository;
import com.factory.central.recipe.persistence.RecipeJsonbCodec;
import com.factory.central.recipe.persistence.RecipeRuleJdbcRepository;
import com.factory.central.recipe.rule.ast.RuleAction;
import com.factory.central.recipe.rule.ast.RuleCondition;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;

@Service
public class RulePromotionProofService {

    private final RecipeRuleJdbcRepository ruleRepository;
    private final RecipeJdbcRepository recipeRepository;
    private final RecipeCommandProposalJdbcRepository proposalRepository;
    private final RecipeCommandAuditReadPort commandAuditRead;
    private final RecipeJsonbCodec jsonb;

    public RulePromotionProofService(
            RecipeRuleJdbcRepository ruleRepository,
            RecipeJdbcRepository recipeRepository,
            RecipeCommandProposalJdbcRepository proposalRepository,
            RecipeCommandAuditReadPort commandAuditRead,
            RecipeJsonbCodec jsonb) {
        this.ruleRepository = ruleRepository;
        this.recipeRepository = recipeRepository;
        this.proposalRepository = proposalRepository;
        this.commandAuditRead = commandAuditRead;
        this.jsonb = jsonb;
    }

    public RuleProofSnapshot snapshotOf(RecipeRule rule) {
        String phaseCode = null;
        if (rule.phaseId() != null) {
            phaseCode =
                    recipeRepository.findPhase(rule.phaseId()).map(p -> p.phaseCode()).orElse(null);
        }
        return new RuleProofSnapshot(
                rule.ruleKey(),
                rule.phaseId(),
                phaseCode,
                canonicalCondition(rule.condition()),
                canonicalAction(rule.action()),
                rule.dwellSeconds(),
                rule.enabled());
    }

    public List<UUID> matchingHistoricalRuleIds(UUID recipeId, RuleProofSnapshot snapshot) {
        List<RecipeRule> all = ruleRepository.listAllForRecipe(recipeId);
        List<UUID> ids = new ArrayList<>();
        for (RecipeRule candidate : all) {
            String phaseCode = null;
            if (candidate.phaseId() != null) {
                phaseCode = recipeRepository
                        .findPhase(candidate.phaseId())
                        .map(p -> p.phaseCode())
                        .orElse(null);
            }
            if (snapshot.matches(
                    candidate.ruleKey(),
                    phaseCode,
                    jsonb.writeRuleCondition(candidate.condition()),
                    jsonb.writeRuleAction(candidate.action()),
                    candidate.dwellSeconds(),
                    candidate.enabled())) {
                ids.add(candidate.id());
            }
        }
        return ids;
    }

    public boolean hasPriorApprovedWrite(UUID recipeId, RuleProofSnapshot snapshot) {
        List<UUID> matching = matchingHistoricalRuleIds(recipeId, snapshot);
        if (matching.isEmpty()) {
            return false;
        }
        return !ackedRuleIds(matching).isEmpty();
    }

    public Set<UUID> ackedRuleIds(List<UUID> matchingRuleIds) {
        if (matchingRuleIds.isEmpty()) {
            return Set.of();
        }
        Set<UUID> acked = new HashSet<>(commandAuditRead.findAckedRecipeRuleIds(matchingRuleIds));
        List<RecipeCommandProposal> proposals =
                proposalRepository.listAcceptedWithCommandByRuleIds(matchingRuleIds);
        if (!proposals.isEmpty()) {
            List<UUID> commandIds = proposals.stream()
                    .map(RecipeCommandProposal::commandId)
                    .filter(Objects::nonNull)
                    .distinct()
                    .toList();
            Map<UUID, CommandStatusSnapshot> statuses = commandAuditRead.findStatusesByCommandIds(commandIds);
            for (RecipeCommandProposal proposal : proposals) {
                UUID cmdId = proposal.commandId();
                if (cmdId == null) {
                    continue;
                }
                CommandStatusSnapshot snap = statuses.get(cmdId);
                if (snap != null && "ACKED".equals(snap.status())) {
                    acked.add(proposal.recipeRuleId());
                }
            }
        }
        return acked;
    }

    public Map<UUID, Boolean> priorApprovedFlagsForVersion(UUID recipeId, List<RecipeRule> rulesOnVersion) {
        if (rulesOnVersion.isEmpty()) {
            return Map.of();
        }
        Map<UUID, List<UUID>> matchingByRule = new HashMap<>();
        Set<UUID> allMatching = new HashSet<>();
        for (RecipeRule rule : rulesOnVersion) {
            RuleProofSnapshot snap = snapshotOf(rule);
            List<UUID> matching = matchingHistoricalRuleIds(recipeId, snap);
            matchingByRule.put(rule.id(), matching);
            allMatching.addAll(matching);
        }
        Set<UUID> acked = ackedRuleIds(new ArrayList<>(allMatching));
        return rulesOnVersion.stream()
                .collect(Collectors.toMap(
                        RecipeRule::id,
                        rule -> matchingByRule.getOrDefault(rule.id(), List.of()).stream().anyMatch(acked::contains)));
    }

    public boolean snapshotsEqual(RuleProofSnapshot a, RuleProofSnapshot b) {
        return a.equals(b);
    }

    private String canonicalCondition(RuleCondition condition) {
        return jsonb.writeRuleCondition(condition);
    }

    private String canonicalAction(RuleAction action) {
        return jsonb.writeRuleAction(action);
    }

    public record RuleProofSnapshot(
            String ruleKey,
            UUID phaseId,
            String phaseCode,
            String conditionJson,
            String actionJson,
            int dwellSeconds,
            boolean enabled) {

        boolean matches(
                String candidateRuleKey,
                String candidatePhaseCode,
                String candidateConditionJson,
                String candidateActionJson,
                int candidateDwellSeconds,
                boolean candidateEnabled) {
            if (!ruleKey.equals(candidateRuleKey)
                    || dwellSeconds != candidateDwellSeconds
                    || enabled != candidateEnabled) {
                return false;
            }
            String leftPhase = phaseCode == null ? null : phaseCode.trim();
            String rightPhase = candidatePhaseCode == null ? null : candidatePhaseCode.trim();
            if (!Objects.equals(leftPhase, rightPhase)) {
                return false;
            }
            return conditionJson.equals(candidateConditionJson) && actionJson.equals(candidateActionJson);
        }
    }
}