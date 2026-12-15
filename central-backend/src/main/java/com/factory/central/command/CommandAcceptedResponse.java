package com.factory.central.command;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.UUID;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record CommandAcceptedResponse(UUID commandId, String status, UUID approvalRequestId) {

    public CommandAcceptedResponse(UUID commandId, String status) {
        this(commandId, status, null);
    }
}
