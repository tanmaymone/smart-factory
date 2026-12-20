package com.factory.central.command.read;

import com.factory.central.command.CommandAuditLog;
import com.factory.central.command.CommandAuditJdbcRepository;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;

@Service
public class RecipeCommandAuditReadService implements RecipeCommandAuditReadPort {

    private final CommandAuditJdbcRepository auditLogRepository;

    public RecipeCommandAuditReadService(CommandAuditJdbcRepository auditLogRepository) {
        this.auditLogRepository = auditLogRepository;
    }

    @Override
    public Map<UUID, CommandStatusSnapshot> findStatusesByCommandIds(Collection<UUID> commandIds) {
        if (commandIds == null || commandIds.isEmpty()) {
            return Map.of();
        }
        List<CommandAuditLog> rows = auditLogRepository.findByCommandIdIn(commandIds);
        Map<UUID, CommandStatusSnapshot> out = new HashMap<>();
        for (CommandAuditLog row : rows) {
            out.put(
                    row.getCommandId(),
                    new CommandStatusSnapshot(
                            row.getStatus() == null ? null : row.getStatus().asString(),
                            row.getRejectionReason()));
        }
        return out;
    }
}
