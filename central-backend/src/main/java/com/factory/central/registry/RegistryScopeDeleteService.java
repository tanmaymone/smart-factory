package com.factory.central.registry;

import com.factory.central.access.ActorContext;
import com.factory.central.access.EdgeSiteCredentialEntity;
import com.factory.central.access.EdgeSiteCredentialRepository;
import com.factory.central.cache.EdgeHealthCache;
import com.factory.central.cache.EdgeHealthEvaluator;
import com.factory.central.cache.EdgeHealthStatus;
import com.factory.central.cache.StalenessProperties;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class RegistryScopeDeleteService {

    private static final Set<String> DEMO_SITE_CODES = Set.of("INDORE", "PUNE");

    private final SiteRepository siteRepository;
    private final LineRepository lineRepository;
    private final TagMappingRepository tagMappingRepository;
    private final EdgeSiteCredentialRepository credentialRepository;
    private final RegistryLivenessService livenessService;
    private final SiteConfigRevisionService revisionService;
    private final EdgeHealthCache edgeHealthCache;
    private final StalenessProperties stalenessProperties;
    private final LogbookRetentionGuard logbookRetentionGuard;
    private final BatchRunRetentionGuard batchRunRetentionGuard;
    private final Clock clock;

  RegistryScopeDeleteService(
            SiteRepository siteRepository,
            LineRepository lineRepository,
            TagMappingRepository tagMappingRepository,
            EdgeSiteCredentialRepository credentialRepository,
            RegistryLivenessService livenessService,
            SiteConfigRevisionService revisionService,
            EdgeHealthCache edgeHealthCache,
            StalenessProperties stalenessProperties,
            LogbookRetentionGuard logbookRetentionGuard,
            Clock clock) {
        this(
                siteRepository,
                lineRepository,
                tagMappingRepository,
                credentialRepository,
                livenessService,
                revisionService,
                edgeHealthCache,
                stalenessProperties,
                logbookRetentionGuard,
                (BatchRunRetentionGuard) null,
                clock);
    }

  @Autowired
  RegistryScopeDeleteService(
            SiteRepository siteRepository,
            LineRepository lineRepository,
            TagMappingRepository tagMappingRepository,
            EdgeSiteCredentialRepository credentialRepository,
            RegistryLivenessService livenessService,
            SiteConfigRevisionService revisionService,
            EdgeHealthCache edgeHealthCache,
            StalenessProperties stalenessProperties,
            LogbookRetentionGuard logbookRetentionGuard,
            ObjectProvider<BatchRunRetentionGuard> batchRunRetentionGuardProvider,
            Clock clock) {
        this(
                siteRepository,
                lineRepository,
                tagMappingRepository,
                credentialRepository,
                livenessService,
                revisionService,
                edgeHealthCache,
                stalenessProperties,
                logbookRetentionGuard,
                batchRunRetentionGuardProvider.getIfAvailable(),
                clock);
    }

    private RegistryScopeDeleteService(
            SiteRepository siteRepository,
            LineRepository lineRepository,
            TagMappingRepository tagMappingRepository,
            EdgeSiteCredentialRepository credentialRepository,
            RegistryLivenessService livenessService,
            SiteConfigRevisionService revisionService,
            EdgeHealthCache edgeHealthCache,
            StalenessProperties stalenessProperties,
            LogbookRetentionGuard logbookRetentionGuard,
            BatchRunRetentionGuard batchRunRetentionGuard,
            Clock clock) {
        this.siteRepository = siteRepository;
        this.lineRepository = lineRepository;
        this.tagMappingRepository = tagMappingRepository;
        this.credentialRepository = credentialRepository;
        this.livenessService = livenessService;
        this.revisionService = revisionService;
        this.edgeHealthCache = edgeHealthCache;
        this.stalenessProperties = stalenessProperties;
        this.logbookRetentionGuard = logbookRetentionGuard;
        this.batchRunRetentionGuard = batchRunRetentionGuard;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public RegistryDeletePreviewResponse previewSite(String siteCode, boolean allowNonDraft) {
        Site site = requireSite(siteCode);
        int lineCount = (int) lineRepository.countBySiteId(site.getId());
        int tagCount = (int) tagMappingRepository.countBySiteId(site.getId());
        int tokens = (int) credentialRepository.countActiveBySiteId(site.getId());
        boolean edgeOnline = isEdgeOnline(site.getId());
        long logbook = logbookRetentionGuard.readingCount(site.getId(), null);
        long batches = batchCount(site.getId(), null);
        List<String> blockers = blockers(site.getLifecycle(), allowNonDraft, edgeOnline, logbook, batches);
        return new RegistryDeletePreviewResponse(
                site.getId(), null, site.getLifecycle(), lineCount, tagCount, tokens, edgeOnline, logbook, blockers);
    }

    @Transactional(readOnly = true)
    public RegistryDeletePreviewResponse previewLine(String siteCode, String lineCode, boolean allowNonDraft) {
        Line line = requireLine(siteCode, lineCode);
        int tagCount = (int) tagMappingRepository.countBySiteIdAndLineId(line.getSiteId(), line.getLineId());
        int tokens = (int) credentialRepository.countActiveBySiteId(line.getSiteId());
        boolean edgeOnline = isEdgeOnline(line.getSiteId());
        long logbook = logbookRetentionGuard.readingCount(line.getSiteId(), line.getLineId());
        long batches = batchCount(line.getSiteId(), line.getLineId());
        List<String> blockers = blockers(line.getLifecycle(), allowNonDraft, edgeOnline, logbook, batches);
        return new RegistryDeletePreviewResponse(
                line.getSiteId(), line.getLineId(), line.getLifecycle(), 0, tagCount, tokens, edgeOnline, logbook, blockers);
    }

    @Transactional
    public void deleteSite(ActorContext actor, String siteCode) {
        deleteSiteInternal(requireSite(siteCode), false);
    }

    @Transactional
    public void deleteLine(ActorContext actor, String siteCode, String lineCode) {
        Line line = requireLine(siteCode, lineCode);
        RegistryDeletePreviewResponse preview = previewLine(siteCode, lineCode, false);
        assertDeletable(preview);
        removeLineTags(line);
        livenessService.evictScope(line.getSiteId(), line.getLineId());
        lineRepository.delete(line);
        revisionService.bump(line.getSiteId());
    }

    @Transactional
    public void clearDemoData(ActorContext actor) {
        for (String siteCode : DEMO_SITE_CODES) {
            siteRepository.findById(siteCode).ifPresent(site -> deleteSiteInternal(site, true));
        }
    }

    private void deleteSiteInternal(Site site, boolean allowNonDraft) {
        RegistryDeletePreviewResponse preview = previewSite(site.getId(), allowNonDraft);
        assertDeletable(preview);
        revokeActiveCredentials(site.getId());
        List<Line> lines = lineRepository.findBySiteId(site.getId());
        for (Line line : lines) {
            removeLineTags(line);
        }
        livenessService.evictScope(site.getId(), null);
        lineRepository.deleteAll(lines);
        siteRepository.delete(site);
    }

    private void removeLineTags(Line line) {
        List<TagMapping> tags =
                tagMappingRepository.findBySiteIdAndLineId(line.getSiteId(), line.getLineId());
        tagMappingRepository.deleteAll(tags);
    }

    private void revokeActiveCredentials(String siteId) {
        var now = clock.instant();
        for (EdgeSiteCredentialEntity row : credentialRepository.findBySiteIdOrderByCreatedAtDesc(siteId)) {
            if (row.getRevokedAt() == null) {
                row.setRevokedAt(now);
                credentialRepository.save(row);
            }
        }
    }

    private void assertDeletable(RegistryDeletePreviewResponse preview) {
        if (preview.blockers().isEmpty()) {
            return;
        }
        String code = preview.blockers().getFirst();
        String message =
                switch (code) {
                    case RegistryErrorCode.REGISTRY_NOT_DRAFT ->
                            "Hard delete allowed only when lifecycle is DRAFT (or use demo clear for seed sites)";
                    case RegistryErrorCode.EDGE_ONLINE ->
                            "Edge collector is ONLINE for site "
                                    + preview.siteCode()
                                    + "; demote or disconnect before delete";
                    case RegistryErrorCode.LOGBOOK_HISTORY_EXISTS ->
                            "Logbook readings exist; archive instead of hard delete";
                    case RegistryErrorCode.BATCH_HISTORY_EXISTS ->
                            "Batch run history exists; archive instead of hard delete";
                    default -> "Delete blocked";
                };
        throw new RegistryException(code, message, HttpStatus.CONFLICT);
    }

    private List<String> blockers(
            RegistryLifecycle lifecycle,
            boolean allowNonDraft,
            boolean edgeOnline,
            long logbookCount,
            long batchCount) {
        List<String> out = new ArrayList<>();
        if (!allowNonDraft && lifecycle != RegistryLifecycle.DRAFT) {
            out.add(RegistryErrorCode.REGISTRY_NOT_DRAFT);
        }
        if (edgeOnline) {
            out.add(RegistryErrorCode.EDGE_ONLINE);
        }
        if (logbookCount > 0) {
            out.add(RegistryErrorCode.LOGBOOK_HISTORY_EXISTS);
        }
        if (batchCount > 0) {
            out.add(RegistryErrorCode.BATCH_HISTORY_EXISTS);
        }
        return List.copyOf(out);
    }

    private long batchCount(String siteId, String lineId) {
        if (batchRunRetentionGuard == null) {
            return 0L;
        }
        return batchRunRetentionGuard.batchRunCount(siteId, lineId);
    }

    private boolean isEdgeOnline(String siteId) {
        return edgeHealthCache
                .get(siteId)
                .map(state -> EdgeHealthEvaluator.evaluateSite(state, clock.instant(), stalenessProperties))
                .map(view -> view.status() == EdgeHealthStatus.ONLINE)
                .orElse(false);
    }

    private Site requireSite(String siteCode) {
        return siteRepository
                .findById(siteCode.trim())
                .orElseThrow(() -> new RegistryException(
                        RegistryErrorCode.SITE_NOT_FOUND,
                        "Site not found: " + siteCode,
                        HttpStatus.NOT_FOUND));
    }

    private Line requireLine(String siteCode, String lineCode) {
        return lineRepository
                .findById(new LineId(siteCode.trim(), lineCode.trim()))
                .orElseThrow(() -> new RegistryException(
                        RegistryErrorCode.LINE_NOT_FOUND,
                        "Line not found: " + siteCode + "/" + lineCode,
                        HttpStatus.NOT_FOUND));
    }
}