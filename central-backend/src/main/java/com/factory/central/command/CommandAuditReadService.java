package com.factory.central.command;

import com.factory.central.command.CommandAuditReadPort.CommandAuditTimelineEntry;
import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CommandAuditReadService implements CommandAuditReadPort {

    private final CommandAuditJdbcRepository auditLogRepository;

    public CommandAuditReadService(CommandAuditJdbcRepository auditLogRepository) {
        this.auditLogRepository = auditLogRepository;
    }

    @Override
    @Transactional(readOnly = true)
    public long countInWindow(String siteId, String lineId, Instant from, Instant to) {
        return auditLogRepository.countForTimeline(siteId, normalizeLine(lineId), from, to);
    }

    @Override
    @Transactional(readOnly = true)
    public List<CommandAuditTimelineEntry> findInWindow(
            String siteId, String lineId, Instant from, Instant to, int limit) {
        int capped = Math.min(Math.max(limit, 0), 2000);
        if (capped == 0) {
            return List.of();
        }
        return auditLogRepository
                .findForTimeline(siteId, normalizeLine(lineId), from, to, capped, 0)
                .stream()
                .map(CommandAuditReadService::toEntry)
                .toList();
    }

    private static String normalizeLine(String lineId) {
        return lineId == null || lineId.isBlank() ? null : lineId.trim();
    }

    private static CommandAuditTimelineEntry toEntry(CommandAuditLog log) {
        return new CommandAuditTimelineEntry(
                log.getCommandId(),
                log.getSiteId(),
                log.getLineId(),
                log.getTagCode(),
                log.getRequestedValue(),
                log.getPreviousValue(),
                log.getAppliedValue(),
                log.getRequestedBy(),
                log.getReason(),
                log.getStatus().asString(),
                log.getRejectionReason(),
                log.getCreatedAt(),
                log.getAckedAt());
    }
}