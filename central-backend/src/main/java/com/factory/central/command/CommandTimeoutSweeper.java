package com.factory.central.command;

import com.factory.central.stream.CommandStreamSink;
import com.factory.central.stream.CommandUpdateEvent;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class CommandTimeoutSweeper {

    private static final Logger log = LoggerFactory.getLogger(CommandTimeoutSweeper.class);

    private final CommandAuditLogRepository auditLogRepository;
    private final CommandAuditWriter auditWriter;
    private final CommandStreamSink commandStreamSink;
    private final CommandProperties commandProperties;
    private final MeterRegistry meterRegistry;
    private final Clock clock;
    private final CommandOutcomeNotifier outcomeNotifier;

    public CommandTimeoutSweeper(
            CommandAuditLogRepository auditLogRepository,
            CommandAuditWriter auditWriter,
            CommandStreamSink commandStreamSink,
            CommandProperties commandProperties,
            MeterRegistry meterRegistry,
            Clock clock,
            CommandOutcomeNotifier outcomeNotifier) {
        this.auditLogRepository = auditLogRepository;
        this.auditWriter = auditWriter;
        this.commandStreamSink = commandStreamSink;
        this.commandProperties = commandProperties;
        this.meterRegistry = meterRegistry;
        this.clock = clock;
        this.outcomeNotifier = outcomeNotifier;
    }

    @Scheduled(fixedDelayString = "${app.command.timeout-sweep-ms:5000}")
    void sweep() {
        sweepExpired(clock.instant());
    }

    /** Package-visible for SF-M44 integration tests. */
    int sweepExpired(Instant now) {
        Instant cutoff = now.minusMillis(commandProperties.getTimeoutMs());
        String reason = "Command timed out after " + commandProperties.getTimeoutMs() + "ms without edge ACK";
        List<CommandAuditLog> expired =
                auditLogRepository.findExpiredDispatched(
                        cutoff, PageRequest.of(0, commandProperties.getTimeoutSweepBatchSize()));
        int timedOut = 0;
        for (CommandAuditLog row : expired) {
            int updated =
                    auditWriter.transitionFromDispatched(
                            row.getCommandId(), CommandStatus.TIMEOUT, null, reason, now);
            if (updated == 1) {
                timedOut++;
                meterRegistry.counter("command.timeouts", "site", row.getSiteId()).increment();
                outcomeNotifier.notifyTerminal(new CommandOutcomeEvent(
                        row.getCommandId(),
                        row.getBatchRunId(),
                        row.getRecipeRuleId(),
                        row.getOriginType(),
                        CommandStatus.TIMEOUT,
                        row.getCreatedAt()));
                commandStreamSink.publishCommand(new CommandUpdateEvent(
                        row.getCommandId().toString(),
                        row.getSiteId(),
                        row.getLineId(),
                        row.getTagCode(),
                        CommandUpdateEvent.Status.TIMEOUT,
                        null,
                        reason,
                        now));
            }
        }
        if (timedOut > 0) {
            log.info("COMMAND timeout sweep transitioned {} row(s)", timedOut);
        }
        return timedOut;
    }
}