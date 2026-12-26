package com.factory.central.command;

import com.factory.central.stream.CommandStreamSink;
import com.factory.central.stream.CommandUpdateEvent;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

@Service
public class CommandAckService {

    private static final Logger log = LoggerFactory.getLogger(CommandAckService.class);

    private final CommandAuditJdbcRepository auditLogRepository;
    private final CommandAuditWriter auditWriter;
    private final CommandStreamSink commandStreamSink;
    private final MeterRegistry meterRegistry;
    private final Clock clock;
    private final CommandOutcomeNotifier outcomeNotifier;

    public CommandAckService(
            CommandAuditJdbcRepository auditLogRepository,
            CommandAuditWriter auditWriter,
            CommandStreamSink commandStreamSink,
            MeterRegistry meterRegistry,
            Clock clock,
            CommandOutcomeNotifier outcomeNotifier) {
        this.auditLogRepository = auditLogRepository;
        this.auditWriter = auditWriter;
        this.commandStreamSink = commandStreamSink;
        this.meterRegistry = meterRegistry;
        this.clock = clock;
        this.outcomeNotifier = outcomeNotifier;
    }

    public void applyAck(
            String topicSiteId,
            String topicLineId,
            UUID commandId,
            String payloadSiteId,
            String payloadLineId,
            String status,
            Object appliedValue,
            String errorMessage,
            Instant executedAt) {
        if (commandId == null) {
            log.warn("Ignoring ACK with missing commandId");
            return;
        }
        if (!topicSiteId.equals(payloadSiteId) || !topicLineId.equals(payloadLineId)) {
            log.warn(
                    "Ignoring ACK commandId={} topic={}/{} payload={}/{}",
                    commandId,
                    topicSiteId,
                    topicLineId,
                    payloadSiteId,
                    payloadLineId);
            return;
        }
        CommandStatus next;
        String rejectionReason = null;
        if ("ACKED".equals(status)) {
            next = CommandStatus.ACKED;
        } else if ("FAILED_EDGE".equals(status)) {
            next = CommandStatus.FAILED_EDGE;
            rejectionReason =
                    errorMessage == null || errorMessage.isBlank() ? "Edge command failed" : errorMessage;
        } else if ("REJECTED".equals(status)) {
            next = CommandStatus.FAILED_EDGE;
            rejectionReason =
                    errorMessage == null || errorMessage.isBlank() ? "Edge rejected command" : errorMessage;
        } else {
            log.warn("Ignoring ACK commandId={} with unsupported status={}", commandId, status);
            return;
        }

        Optional<CommandAuditLog> existing = auditLogRepository.findByCommandId(commandId);
        if (existing.isEmpty()) {
            log.warn("Ignoring ACK for unknown commandId={}", commandId);
            return;
        }

        Instant ackedAt = executedAt != null ? executedAt : clock.instant();
        String applied = appliedValue == null ? null : String.valueOf(appliedValue);
        int updated = auditWriter.transitionFromDispatched(commandId, next, applied, rejectionReason, ackedAt);
        if (updated != 1) {
            CommandStatus current = auditLogRepository.findByCommandId(commandId)
                    .map(CommandAuditLog::getStatus)
                    .orElse(null);
            if (current == CommandStatus.TIMEOUT) {
                meterRegistry.counter("command.acks", "status", "LATE_AFTER_TIMEOUT").increment();
                log.warn(
                        "Late ACK ignored after timeout commandId={} arrivedStatus={} currentStatus=TIMEOUT appliedValue={}",
                        commandId,
                        next,
                        applied);
            } else {
                log.info(
                        "ACK ignored for commandId={} arrivedStatus={} currentStatus={} (no transition)",
                        commandId,
                        next,
                        current);
            }
            return;
        }
        meterRegistry.counter("command.acks", "status", next.name()).increment();
        CommandAuditLog row = auditWriter.require(commandId);
        outcomeNotifier.notifyTerminal(new CommandOutcomeEvent(
                row.getCommandId(),
                row.getRecipeId(),
                row.getRecipeVersionId(),
                row.getOriginType(),
                next,
                row.getCreatedAt()));
        commandStreamSink.publishCommand(new CommandUpdateEvent(
                row.getCommandId().toString(),
                row.getSiteId(),
                row.getLineId(),
                row.getTagCode(),
                next.asString(),
                appliedValue,
                rejectionReason,
                ackedAt));
    }
}
