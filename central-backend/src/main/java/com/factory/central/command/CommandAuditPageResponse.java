package com.factory.central.command;

import java.util.List;

public record CommandAuditPageResponse(
        List<CommandAuditResponse> items,
        int page,
        int size,
        long totalElements,
        int totalPages) {

    static CommandAuditPageResponse of(
            List<CommandAuditResponse> items, int page, int size, long totalElements) {
        int totalPages = size > 0 ? (int) Math.ceil((double) totalElements / size) : 0;
        return new CommandAuditPageResponse(items, page, size, totalElements, totalPages);
    }
}