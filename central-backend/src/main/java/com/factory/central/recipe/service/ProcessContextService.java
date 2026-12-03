package com.factory.central.recipe.service;

import com.factory.central.logbook.LogbookEquipmentLookup;
import com.factory.central.logbook.LogbookEquipmentLookup.EquipmentScopeInfo;
import com.factory.central.recipe.domain.ControlEffect;
import com.factory.central.recipe.domain.LineProcessProfile;
import com.factory.central.recipe.domain.RecipeErrorCode;
import com.factory.central.recipe.domain.RecipeException;
import com.factory.central.recipe.domain.TagProcessSemantics;
import com.factory.central.recipe.persistence.LineProcessProfileJdbcRepository;
import com.factory.central.recipe.persistence.TagProcessSemanticsJdbcRepository;
import com.factory.central.recipe.web.dto.ProcessContextDtos;
import com.factory.central.recipe.web.dto.ProcessContextDtos.ControlEffectDto;
import com.factory.central.recipe.web.dto.ProcessContextDtos.LineProcessProfileResponse;
import com.factory.central.recipe.web.dto.ProcessContextDtos.TagProcessSemanticsResponse;
import com.factory.central.registry.RegistryScopeLookup;
import com.factory.central.registry.RegistryScopeLookup.LineTagInfo;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ProcessContextService {

    private final LineProcessProfileJdbcRepository profileRepository;
    private final TagProcessSemanticsJdbcRepository semanticsRepository;
    private final RegistryScopeLookup scopeLookup;
    private final LogbookEquipmentLookup equipmentLookup;
    private final Clock clock;

    public ProcessContextService(
            LineProcessProfileJdbcRepository profileRepository,
            TagProcessSemanticsJdbcRepository semanticsRepository,
            RegistryScopeLookup scopeLookup,
            LogbookEquipmentLookup equipmentLookup,
            Clock clock) {
        this.profileRepository = profileRepository;
        this.semanticsRepository = semanticsRepository;
        this.scopeLookup = scopeLookup;
        this.equipmentLookup = equipmentLookup;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public LineProcessProfileResponse getProfile(String siteId, String lineId) {
        requireLine(siteId, lineId);
        LineProcessProfile profile = profileRepository
                .find(siteId, lineId)
                .orElseThrow(() -> notFound(RecipeErrorCode.LINE_PROFILE_NOT_FOUND, "Line process profile not found"));
        return toProfileResponse(profile);
    }

    @Transactional
    public LineProcessProfileResponse upsertProfile(String siteId, String lineId, ProcessContextDtos.LineProcessProfileUpsertRequest request, String actorId) {
        requireLine(siteId, lineId);
        Instant now = clock.instant();
        LineProcessProfile profile = new LineProcessProfile(
                siteId,
                lineId,
                request.processType().trim(),
                request.unitOperations(),
                request.utilitiesSummary(),
                request.vesselConstraints(),
                request.safetyNotes(),
                actorId,
                now);
        profileRepository.upsert(profile);
        return toProfileResponse(profile);
    }

    @Transactional(readOnly = true)
    public List<TagProcessSemanticsResponse> listSemantics(String siteId, String lineId) {
        requireLine(siteId, lineId);
        return semanticsRepository.listByLine(siteId, lineId).stream().map(this::toSemanticsResponse).toList();
    }

    @Transactional(readOnly = true)
    public TagProcessSemanticsResponse getSemantics(UUID tagId) {
        TagProcessSemantics row = semanticsRepository
                .findByTagId(tagId)
                .orElseThrow(() -> notFound(RecipeErrorCode.TAG_SEMANTICS_NOT_FOUND, "Tag semantics not found"));
        return toSemanticsResponse(row);
    }

    @Transactional
    public TagProcessSemanticsResponse upsertSemantics(UUID tagId, ProcessContextDtos.TagProcessSemanticsUpsertRequest request, String actorId) {
        LineTagInfo tag = scopeLookup
                .findLineTag(tagId)
                .orElseThrow(() -> notFound(RecipeErrorCode.TAG_NOT_FOUND, "Tag not found"));
        UUID equipmentId = resolveEquipment(tag.siteId(), tag.lineId(), request.equipmentId(), null, null);
        List<ControlEffect> effects = validateEffects(tag.siteId(), tag.lineId(), request.controlEffects());
        Instant now = clock.instant();
        TagProcessSemantics row = new TagProcessSemantics(
                tagId,
                tag.siteId(),
                tag.lineId(),
                tag.tagCode(),
                equipmentId,
                request.equipmentLabel(),
                request.signalRole(),
                effects,
                request.operatingNotes(),
                actorId,
                now);
        semanticsRepository.upsert(row);
        return toSemanticsResponse(row);
    }

    @Transactional
    public void deleteSemantics(UUID tagId) {
        if (!semanticsRepository.delete(tagId)) {
            throw notFound(RecipeErrorCode.TAG_SEMANTICS_NOT_FOUND, "Tag semantics not found");
        }
    }

  UUID resolveEquipment(
            String siteId, String lineId, UUID equipmentId, String equipmentBusinessId, List<String> errors) {
        if (equipmentId == null && (equipmentBusinessId == null || equipmentBusinessId.isBlank())) {
            return null;
        }
        EquipmentScopeInfo equipment =
                equipmentId != null
                        ? equipmentLookup
                                .findById(equipmentId)
                                .orElseThrow(() -> unprocessable(RecipeErrorCode.EQUIPMENT_NOT_FOUND, "Equipment not found"))
                        : equipmentLookup
                                .findByBusinessId(siteId, lineId, equipmentBusinessId.trim())
                                .orElseThrow(() -> unprocessable(RecipeErrorCode.EQUIPMENT_NOT_FOUND, "Equipment not found"));
        if (!siteId.equals(equipment.siteId()) || !lineId.equals(equipment.lineId())) {
            if (errors != null) {
                errors.add(RecipeErrorCode.EQUIPMENT_SCOPE_MISMATCH);
                return null;
            }
            throw unprocessable(RecipeErrorCode.EQUIPMENT_SCOPE_MISMATCH, "Equipment scope mismatch");
        }
        return equipment.id();
    }

    List<ControlEffect> validateEffects(String siteId, String lineId, List<ControlEffectDto> dtos) {
        List<ControlEffectDto> items = dtos == null ? List.of() : dtos;
        Set<String> targets = new HashSet<>();
        List<ControlEffect> out = new ArrayList<>(items.size());
        for (ControlEffectDto dto : items) {
            if (!targets.add(dto.targetTagCode().trim())) {
                throw unprocessable(RecipeErrorCode.INVALID_TARGET_TAG, "Duplicate control effect target tag");
            }
            if (scopeLookup.findLineTagByCode(siteId, lineId, dto.targetTagCode().trim()).isEmpty()) {
                throw unprocessable(RecipeErrorCode.INVALID_TARGET_TAG, "Control effect target tag not found on line");
            }
            out.add(new ControlEffect(dto.targetTagCode().trim(), dto.direction(), dto.deadTimeSec(), dto.gainNote()));
        }
        return out;
    }

    private void requireLine(String siteId, String lineId) {
        if (scopeLookup.findLine(siteId, lineId).isEmpty()) {
            throw notFound(RecipeErrorCode.LINE_NOT_FOUND, "Line not found");
        }
    }

    private TagProcessSemanticsResponse toSemanticsResponse(TagProcessSemantics row) {
        String equipmentBusinessId = null;
        if (row.equipmentId() != null) {
            equipmentBusinessId = equipmentLookup
                    .findById(row.equipmentId())
                    .map(EquipmentScopeInfo::businessId)
                    .orElse(null);
        }
        List<ControlEffectDto> effects =
                row.controlEffects().stream()
                        .map(e -> new ControlEffectDto(e.targetTagCode(), e.direction(), e.deadTimeSec(), e.gainNote()))
                        .toList();
        return new TagProcessSemanticsResponse(
                row.tagId(),
                row.siteId(),
                row.lineId(),
                row.tagCode(),
                row.equipmentId(),
                equipmentBusinessId,
                row.signalRole(),
                row.equipmentLabel(),
                effects,
                row.operatingNotes(),
                row.ownerActorId(),
                row.updatedAt());
    }

    private static LineProcessProfileResponse toProfileResponse(LineProcessProfile profile) {
        return new LineProcessProfileResponse(
                profile.siteId(),
                profile.lineId(),
                profile.processType(),
                profile.unitOperations(),
                profile.utilitiesSummary(),
                profile.vesselConstraints(),
                profile.safetyNotes(),
                profile.ownerActorId(),
                profile.updatedAt());
    }

    private static RecipeException notFound(String code, String message) {
        return new RecipeException(code, message, HttpStatus.NOT_FOUND);
    }

    private static RecipeException unprocessable(String code, String message) {
        return new RecipeException(code, message, HttpStatus.UNPROCESSABLE_ENTITY);
    }
}