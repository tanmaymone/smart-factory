package com.factory.central.registry;

import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class RegistryScopeLookupService implements RegistryScopeLookup {

    private final SiteRepository siteRepository;
    private final LineRepository lineRepository;
    private final TagMappingRepository tagMappingRepository;

    public RegistryScopeLookupService(
            SiteRepository siteRepository,
            LineRepository lineRepository,
            TagMappingRepository tagMappingRepository) {
        this.siteRepository = siteRepository;
        this.lineRepository = lineRepository;
        this.tagMappingRepository = tagMappingRepository;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<SiteScopeInfo> findSite(String siteId) {
        if (siteId == null || siteId.isBlank()) {
            return Optional.empty();
        }
        return siteRepository.findById(siteId.trim()).map(site -> new SiteScopeInfo(
                site.getId(), site.getName(), site.getLifecycle()));
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<LineScopeInfo> findLine(String siteId, String lineId) {
        if (siteId == null || siteId.isBlank() || lineId == null || lineId.isBlank()) {
            return Optional.empty();
        }
        Optional<Site> site = siteRepository.findById(siteId.trim());
        Optional<Line> line = lineRepository.findById(new LineId(siteId.trim(), lineId.trim()));
        if (site.isEmpty() || line.isEmpty()) {
            return Optional.empty();
        }
        Site s = site.get();
        Line l = line.get();
        return Optional.of(new LineScopeInfo(
                s.getId(),
                l.getLineId(),
                s.getName(),
                l.getName(),
                s.getLifecycle(),
                l.getLifecycle()));
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<TagScopeInfo> findTag(UUID tagId) {
        if (tagId == null) {
            return Optional.empty();
        }
        return tagMappingRepository.findById(tagId).map(this::toTagScope);
    }

    private TagScopeInfo toTagScope(TagMapping tag) {
        return new TagScopeInfo(
                tag.getId(),
                tag.getSiteId(),
                tag.getLineId(),
                tag.getTagCode(),
                tag.getUnit(),
                tag.getMinValue(),
                tag.getMaxValue());
    }
}