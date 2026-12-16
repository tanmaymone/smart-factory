package com.factory.central.hmi.service;

import com.factory.central.hmi.ast.ClickNavigateScreen;
import com.factory.central.hmi.ast.ClickOpenWriteModal;
import com.factory.central.hmi.ast.HmiElement;
import com.factory.central.hmi.ast.WriteFieldElement;
import com.factory.central.hmi.domain.HmiErrorCode;
import com.factory.central.hmi.domain.HmiErrorResponse;
import com.factory.central.hmi.domain.HmiException;
import com.factory.central.hmi.persistence.HmiScreenRow;
import com.factory.central.registry.RegistryLivenessService;
import com.factory.central.registry.TagMapping;
import com.factory.central.registry.TagMappingRepository;
import com.factory.central.hmi.persistence.HmiJdbcRepository;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

@Component
public class HmiPublishValidator {

    private final RegistryLivenessService livenessService;
    private final TagMappingRepository tagMappingRepository;
    private final HmiJdbcRepository hmiRepository;

    public HmiPublishValidator(
            RegistryLivenessService livenessService,
            TagMappingRepository tagMappingRepository,
            HmiJdbcRepository hmiRepository) {
        this.livenessService = livenessService;
        this.tagMappingRepository = tagMappingRepository;
        this.hmiRepository = hmiRepository;
    }

    public void validateForPublish(HmiScreenRow screen, List<HmiElement> elements, List<String> referencedTags) {
        if (!livenessService.isLineLive(screen.siteId(), screen.lineId())) {
            throw new HmiException(HmiErrorCode.TAG_NOT_ACTIVE, "Line is not ACTIVE", HttpStatus.UNPROCESSABLE_ENTITY);
        }
        List<HmiErrorResponse.FieldErrorDetail> errors = new ArrayList<>();
        for (String tagCode : referencedTags) {
            Optional<TagMapping> tagOpt =
                    tagMappingRepository.findBySiteIdAndLineIdAndTagCode(screen.siteId(), screen.lineId(), tagCode);
            if (tagOpt.isEmpty()) {
                errors.add(new HmiErrorResponse.FieldErrorDetail("referencedTagCodes", "tag not found: " + tagCode));
                continue;
            }
            TagMapping tag = tagOpt.get();
            if (!livenessService.isLive(tag)) {
                errors.add(new HmiErrorResponse.FieldErrorDetail("referencedTagCodes", "tag not ACTIVE: " + tagCode));
            }
        }
        if (!errors.isEmpty()) {
            String code = errors.stream().anyMatch(e -> e.message().contains("not found"))
                    ? HmiErrorCode.TAG_NOT_FOUND
                    : HmiErrorCode.TAG_NOT_ACTIVE;
            throw new HmiException(code, "Tag validation failed", HttpStatus.UNPROCESSABLE_ENTITY, errors);
        }
        validateWriteActions(screen, elements);
        validateNavigateTargets(screen, elements);
    }

    private void validateWriteActions(HmiScreenRow screen, List<HmiElement> elements) {
        for (HmiElement el : elements) {
            if (el.click() instanceof ClickOpenWriteModal write) {
                TagMapping tag = requireWritableTag(screen, write.tagCode());
                if (write.presetValue() != null) {
                    Double preset = write.presetValue();
                    if (tag.getMinValue() != null && preset < tag.getMinValue()) {
                        throw new HmiException(
                                HmiErrorCode.PRESET_OUT_OF_BOUNDS, "Preset below min", HttpStatus.UNPROCESSABLE_ENTITY);
                    }
                    if (tag.getMaxValue() != null && preset > tag.getMaxValue()) {
                        throw new HmiException(
                                HmiErrorCode.PRESET_OUT_OF_BOUNDS, "Preset above max", HttpStatus.UNPROCESSABLE_ENTITY);
                    }
                }
            } else if (el instanceof WriteFieldElement writeField) {
                requireWritableTag(screen, writeField.tagCode());
            }
        }
    }

    private TagMapping requireWritableTag(HmiScreenRow screen, String tagCode) {
        TagMapping tag = tagMappingRepository
                .findBySiteIdAndLineIdAndTagCode(screen.siteId(), screen.lineId(), tagCode)
                .orElseThrow(() -> new HmiException(
                        HmiErrorCode.TAG_NOT_FOUND, "Tag not found", HttpStatus.UNPROCESSABLE_ENTITY));
        if (!tag.isWritable()) {
            throw new HmiException(
                    HmiErrorCode.TAG_NOT_WRITABLE, "Tag is not writable", HttpStatus.UNPROCESSABLE_ENTITY);
        }
        return tag;
    }

    private void validateNavigateTargets(HmiScreenRow screen, List<HmiElement> elements) {
        for (HmiElement el : elements) {
            if (el.click() instanceof ClickNavigateScreen nav) {
                if (nav.screenCode().equals(screen.screenCode())) {
                    throw new HmiException(
                            HmiErrorCode.NAVIGATE_TARGET_NOT_FOUND,
                            "Navigate target must be a different screen",
                            HttpStatus.UNPROCESSABLE_ENTITY);
                }
                hmiRepository
                        .findScreenByCode(screen.siteId(), screen.lineId(), nav.screenCode())
                        .orElseThrow(() -> new HmiException(
                                HmiErrorCode.NAVIGATE_TARGET_NOT_FOUND,
                                "Navigate target not found",
                                HttpStatus.UNPROCESSABLE_ENTITY));
            }
        }
    }
}