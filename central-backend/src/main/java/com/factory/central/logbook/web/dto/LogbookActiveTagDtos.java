package com.factory.central.logbook.web.dto;

import com.factory.central.logbook.web.dto.LogbookDtos.LogbookParameterResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;

public final class LogbookActiveTagDtos {

    private LogbookActiveTagDtos() {}

    public record EligibleActiveTagResponse(
            UUID tagId,
            String siteId,
            String lineId,
            String tagCode,
            String description,
            String dataType,
            String unit,
            Double minValue,
            Double maxValue,
            boolean writable,
            String suggestedParameterName,
            int alreadyLinkedCount) {}

    public record CreateParametersFromActiveTagsRequest(
            @NotBlank @Size(max = 64) String siteId,
            @NotBlank @Size(max = 64) String lineId,
            UUID equipmentId,
            @Size(max = 128) String equipmentBusinessId,
            @Size(max = 128) String areaName,
            @NotEmpty @Size(min = 1, max = 200) @Valid List<ActiveTagParameterSpec> items) {

        public record ActiveTagParameterSpec(
                UUID tagId,
                @Size(max = 128) String parameterName,
                @Size(max = 64) String unit,
                Double minValue,
                Double maxValue,
                Double discrepancyDelta) {}
    }

    public record CreateParametersFromActiveTagsResponse(
            UUID equipmentId,
            String siteId,
            String lineId,
            String equipmentBusinessId,
            String areaName,
            UUID qrToken,
            String qrUrl,
            boolean equipmentCreated,
            int parametersCreated,
            int parametersUpdated,
            List<LogbookParameterResponse> parameters) {}
}