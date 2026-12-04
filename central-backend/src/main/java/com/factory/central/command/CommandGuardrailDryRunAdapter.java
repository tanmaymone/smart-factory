package com.factory.central.command;

import com.factory.central.cache.EdgeHealthCache;
import com.factory.central.cache.EdgeHealthEvaluator;
import com.factory.central.cache.EdgeHealthStatus;
import com.factory.central.cache.EdgeHealthView;
import com.factory.central.cache.LatestTagCache;
import com.factory.central.cache.LatestTagState;
import com.factory.central.cache.StalenessProperties;
import com.factory.central.cache.TagFreshness;
import com.factory.central.command.ai.CommandGuardrailDryRunPort;
import com.factory.central.registry.RegistryLivenessService;
import com.factory.central.registry.TagMapping;
import com.factory.central.registry.TagMappingRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import org.springframework.stereotype.Component;

@Component
public class CommandGuardrailDryRunAdapter implements CommandGuardrailDryRunPort {

    private final TagMappingRepository tagMappingRepository;
    private final RegistryLivenessService livenessService;
    private final LatestTagCache latestTagCache;
    private final EdgeHealthCache edgeHealthCache;
    private final StalenessProperties stalenessProperties;
    private final InterlockEvaluator interlockEvaluator;
    private final Clock clock;

    public CommandGuardrailDryRunAdapter(
            TagMappingRepository tagMappingRepository,
            RegistryLivenessService livenessService,
            LatestTagCache latestTagCache,
            EdgeHealthCache edgeHealthCache,
            StalenessProperties stalenessProperties,
            InterlockEvaluator interlockEvaluator,
            Clock clock) {
        this.tagMappingRepository = tagMappingRepository;
        this.livenessService = livenessService;
        this.latestTagCache = latestTagCache;
        this.edgeHealthCache = edgeHealthCache;
        this.stalenessProperties = stalenessProperties;
        this.interlockEvaluator = interlockEvaluator;
        this.clock = clock;
    }

    @Override
    public GuardrailDryRunResult evaluate(GuardrailDryRunRequest request) {
        List<String> codes = new ArrayList<>();
        List<String> details = new ArrayList<>();
        String tagCode = request.tagCode() == null ? null : request.tagCode().trim();
        List<String> allowed = request.allowedManipulatedTags() == null
                ? List.of()
                : request.allowedManipulatedTags().stream()
                        .map(t -> t == null ? "" : t.trim().toUpperCase(Locale.ROOT))
                        .toList();
        if (tagCode == null || tagCode.isEmpty()) {
            codes.add("TAG_NOT_FOUND");
            details.add("tagCode is required");
            return new GuardrailDryRunResult(List.copyOf(codes), List.copyOf(details));
        }
        boolean inPhase = allowed.stream().anyMatch(a -> a.equalsIgnoreCase(tagCode));
        if (!inPhase) {
            codes.add("TAG_NOT_IN_PHASE_ALLOWED_MANIPULATED");
            details.add("Tag is not in current phase allowed_manipulated_tags");
        }
        Optional<TagMapping> tagOpt =
                tagMappingRepository.findBySiteIdAndLineIdAndTagCode(request.siteId(), request.lineId(), tagCode);
        if (tagOpt.isEmpty()) {
            codes.add("TAG_NOT_FOUND");
            details.add("Tag not found in registry");
            return new GuardrailDryRunResult(List.copyOf(codes), List.copyOf(details));
        }
        TagMapping tag = tagOpt.get();
        if (!livenessService.isLive(tag)) {
            codes.add("TAG_NOT_ACTIVE");
            details.add("Tag or scope is not ACTIVE");
        }
        if (!tag.isWritable()) {
            codes.add("TAG_NOT_WRITABLE");
            details.add("Tag is not writable");
        }
        CommandTargetValue.Parsed parsed = null;
        try {
            parsed = CommandTargetValue.parse(tag, request.targetValue());
            CommandTargetValue.assertWithinBounds(tag, parsed.value());
            LatestTagState latest =
                    latestTagCache.get(tag.getSiteId(), tag.getLineId(), tag.getTagCode()).orElse(null);
            NodeWriteGuard.check(
                    tag.getDataType(),
                    latest == null ? null : latest.observedDataType(),
                    latest == null ? null : latest.nodeWritable());
        } catch (CommandException ex) {
            codes.add(ex.getCode());
            details.add(ex.getMessage());
        }
        Instant now = clock.instant();
        EdgeHealthView edge = EdgeHealthEvaluator.evaluateSite(
                edgeHealthCache.get(request.siteId()).orElse(null), now, stalenessProperties);
        if (edge.status() != EdgeHealthStatus.ONLINE || edge.stale()) {
            codes.add("EDGE_NOT_ONLINE");
            details.add("Edge is not ONLINE");
        } else {
            LatestTagState latest =
                    latestTagCache.get(tag.getSiteId(), tag.getLineId(), tag.getTagCode()).orElse(null);
            if (latest != null) {
                TagFreshness freshness = EdgeHealthEvaluator.evaluateTag(latest, edge, now, stalenessProperties);
                if (freshness.stale()) {
                    codes.add("TAG_STALE");
                    details.add(freshness.staleReason() == null ? "TAG_STALE" : freshness.staleReason());
                }
            }
        }
        if (parsed != null) {
            Optional<String> interlock = interlockEvaluator.evaluate(
                    tag.getInterlockRuleKey(), new InterlockContext(tag, parsed.value(), latestTagCache));
            if (interlock.isPresent()) {
                codes.add(CommandErrorCode.INTERLOCK_REJECTED);
                details.add(interlock.get());
            }
        }
        return new GuardrailDryRunResult(List.copyOf(codes), List.copyOf(details));
    }
}