package com.factory.central.registry;

import com.factory.central.registry.ActiveTagLookup.ActiveTagInfo;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ActiveTagLookupService implements ActiveTagLookup {

    private final TagMappingRepository tagMappingRepository;
    private final RegistryLivenessService livenessService;

    public ActiveTagLookupService(TagMappingRepository tagMappingRepository, RegistryLivenessService livenessService) {
        this.tagMappingRepository = tagMappingRepository;
        this.livenessService = livenessService;
    }

    @Override
    @Transactional(readOnly = true)
    public List<ActiveTagInfo> listActiveTags(String siteId, String lineId) {
        if (siteId == null || siteId.isBlank() || lineId == null || lineId.isBlank()) {
            return List.of();
        }
        return tagMappingRepository.findBySiteIdAndLineId(siteId.trim(), lineId.trim()).stream()
                .filter(livenessService::isLive)
                .map(this::toInfo)
                .sorted((a, b) -> a.tagCode().compareToIgnoreCase(b.tagCode()))
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<ActiveTagInfo> findActiveTag(UUID tagId) {
        if (tagId == null) {
            return Optional.empty();
        }
        return tagMappingRepository.findById(tagId).filter(livenessService::isLive).map(this::toInfo);
    }

    @Override
    @Transactional(readOnly = true)
    public Map<UUID, ActiveTagInfo> findActiveTagsByIds(Collection<UUID> tagIds) {
        if (tagIds == null || tagIds.isEmpty()) {
            return Map.of();
        }
        Map<UUID, ActiveTagInfo> out = new HashMap<>();
        for (TagMapping tag : tagMappingRepository.findAllById(tagIds)) {
            if (livenessService.isLive(tag)) {
                out.put(tag.getId(), toInfo(tag));
            }
        }
        return Map.copyOf(out);
    }

    private ActiveTagInfo toInfo(TagMapping tag) {
        return new ActiveTagInfo(
                tag.getId(),
                tag.getSiteId(),
                tag.getLineId(),
                tag.getTagCode(),
                tag.getDescription(),
                tag.getDataType().name(),
                tag.getUnit(),
                tag.getMinValue(),
                tag.getMaxValue(),
                tag.isWritable());
    }
}