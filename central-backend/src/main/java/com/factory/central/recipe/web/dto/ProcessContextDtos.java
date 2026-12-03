package com.factory.central.recipe.web.dto;

import com.factory.central.recipe.domain.ControlDirection;
import com.factory.central.recipe.domain.SignalRole;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class ProcessContextDtos {

    private ProcessContextDtos() {}

    public record LineProcessProfileUpsertRequest(
            @NotBlank @Size(max = 128) String processType,
            @Size(max = 4000) String unitOperations,
            @Size(max = 4000) String utilitiesSummary,
            @Size(max = 4000) String vesselConstraints,
            @Size(max = 4000) String safetyNotes) {}

    public record LineProcessProfileResponse(
            String siteId,
            String lineId,
            String processType,
            String unitOperations,
            String utilitiesSummary,
            String vesselConstraints,
            String safetyNotes,
            String ownerActorId,
            Instant updatedAt) {}

    public record ControlEffectDto(
            @NotBlank @Size(max = 128) String targetTagCode,
            @NotNull ControlDirection direction,
            @PositiveOrZero Double deadTimeSec,
            @Size(max = 512) String gainNote) {}

    public record TagProcessSemanticsUpsertRequest(
            UUID equipmentId,
            @Size(max = 128) String equipmentLabel,
            @NotNull SignalRole signalRole,
            @Size(max = 50) List<@Valid ControlEffectDto> controlEffects,
            @Size(max = 4000) String operatingNotes) {}

    public record TagProcessSemanticsResponse(
            UUID tagId,
            String siteId,
            String lineId,
            String tagCode,
            UUID equipmentId,
            String equipmentBusinessId,
            SignalRole signalRole,
            String equipmentLabel,
            List<ControlEffectDto> controlEffects,
            String operatingNotes,
            String ownerActorId,
            Instant updatedAt) {}

    public record TagSemanticsImportRowRequest(
            String tagCode,
            UUID equipmentId,
            String equipmentBusinessId,
            String equipmentLabel,
            String signalRole,
            List<ControlEffectDto> controlEffects,
            String operatingNotes) {}

    public record TagSemanticsImportRowError(String field, String code, String message) {}

    public enum TagSemanticsImportOutcome {
        CREATED,
        UPDATED,
        FAILED
    }

    public record TagSemanticsImportRowResult(
            int index,
            Integer sourceLine,
            String tagCode,
            TagSemanticsImportOutcome outcome,
            UUID tagId,
            List<TagSemanticsImportRowError> errors) {}

    public record TagSemanticsImportResponse(
            int received,
            int created,
            int updated,
            int failed,
            List<TagSemanticsImportRowResult> rows) {}
}