package com.factory.central.logbook.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.UUID;

public final class LogbookAreaDtos {

    private LogbookAreaDtos() {}

    public record LogbookAreaCreateRequest(
            @NotBlank @Size(max = 64) String siteId,
            @NotBlank @Size(max = 64) String lineId,
            @NotBlank @Size(max = 128) String name) {}

    public record LogbookAreaRenameRequest(@NotBlank @Size(max = 128) String name) {}

    public record LogbookAreaResponse(UUID id, String siteId, String lineId, String name) {}
}