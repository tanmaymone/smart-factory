package com.factory.central.hmi.web.dto;

import com.factory.central.hmi.ast.HmiElement;
import com.factory.central.hmi.domain.HmiVersionStatus;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.validation.constraints.NotNull;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class HmiDtos {

    private HmiDtos() {}

    public record HmiScreenCreateRequest(
            @NotNull String siteId,
            @NotNull String lineId,
            @NotNull String screenCode,
            @NotNull String name,
            boolean isDefault) {}

    public record HmiScreenPatchRequest(String name, Boolean isDefault) {}

    public record HmiScreenResponse(
            UUID id,
            String siteId,
            String lineId,
            String screenCode,
            String name,
            boolean isDefault,
            String ownerActorId,
            Instant createdAt,
            Instant updatedAt,
            Integer publishedVersionNumber) {}

    public record HmiDraftCreateRequest(
            @NotNull Integer canvasWidth, @NotNull Integer canvasHeight, JsonNode elements) {}

    public record HmiDraftUpdateRequest(
            @NotNull Integer expectedRevision,
            @NotNull Integer canvasWidth,
            @NotNull Integer canvasHeight,
            JsonNode elements) {}

    public record HmiPublishRequest(@NotNull Integer expectedRevision) {}

    public record HmiVersionResponse(
            UUID id,
            UUID screenId,
            int versionNumber,
            HmiVersionStatus status,
            int revision,
            int canvasWidth,
            int canvasHeight,
            boolean hasBackground,
            String backgroundContentType,
            List<HmiElement> elements,
            List<String> referencedTagCodes,
            String configHash,
            String ownerActorId,
            String createdBy,
            String publishedBy,
            Instant createdAt,
            Instant publishedAt) {}

    public record HmiTagMeta(
            String tagCode,
            String description,
            String unit,
            String dataType,
            boolean writable,
            Double minValue,
            Double maxValue,
            String lifecycle) {}

    public record HmiRuntimeScreen(
            UUID id, String screenCode, String name, boolean isDefault, String siteId, String lineId) {}

    public record HmiRuntimeResponse(
            HmiRuntimeScreen screen, HmiVersionResponse version, List<HmiTagMeta> tags) {}

    public record HmiBackgroundResponse(String contentType, long byteSize, int revision) {}

    public record HmiBackgroundRemoveResponse(int revision) {}
}