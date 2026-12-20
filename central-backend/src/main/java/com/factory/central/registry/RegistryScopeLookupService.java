package com.factory.central.registry;

import java.util.Comparator;
import java.util.List;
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
                site.getId(), site.getName(), site.getTimezone(), site.getLifecycle()));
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

    @Override
    @Transactional(readOnly = true)
    public Optional<LineTagInfo> findLineTag(UUID tagId) {
        if (tagId == null) {
            return Optional.empty();
        }
        return tagMappingRepository.findById(tagId).map(this::toLineTag);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<LineTagInfo> findLineTagByCode(String siteId, String lineId, String tagCode) {
        if (siteId == null || siteId.isBlank() || lineId == null || lineId.isBlank() || tagCode == null || tagCode.isBlank()) {
            return Optional.empty();
        }
        return tagMappingRepository
                .findBySiteIdAndLineIdAndTagCode(siteId.trim(), lineId.trim(), tagCode.trim())
                .map(this::toLineTag);
    }

    @Override
    @Transactional(readOnly = true)
    public List<LineTagInfo> listLineTags(String siteId, String lineId) {
        if (siteId == null || siteId.isBlank() || lineId == null || lineId.isBlank()) {
            return List.of();
        }
        return tagMappingRepository.findBySiteIdAndLineId(siteId.trim(), lineId.trim()).stream()
                .map(this::toLineTag)
                .sorted(Comparator.comparing(LineTagInfo::tagCode, String.CASE_INSENSITIVE_ORDER))
                .toList();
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

    private LineTagInfo toLineTag(TagMapping tag) {
        return new LineTagInfo(
                tag.getId(),
                tag.getSiteId(),
                tag.getLineId(),
                tag.getTagCode(),
                tag.getDescription(),
                tag.getDataType().name(),
                tag.getUnit(),
                tag.getMinValue(),
                tag.getMaxValue(),
                tag.getDeadband(),
                tag.isWritable(),
                tag.isCritical(),
                tag.getLifecycle());
    }
}