package com.factory.central.recipe.service;

import com.factory.central.command.CommandAuditLog;
import com.factory.central.command.CommandAuditLogRepository;
import com.factory.central.command.CommandOutcomeEvent;
import com.factory.central.command.CommandOutcomeListener;
import com.factory.central.command.CommandStatus;
import com.factory.central.recipe.RecipeMetrics;
import com.factory.central.recipe.RecipeProperties;
import com.factory.central.recipe.domain.BatchRun;
import com.factory.central.recipe.persistence.BatchRunJdbcRepository;
import com.factory.central.stream.BatchStreamEvent;
import com.factory.central.stream.BatchStreamSink;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Lazy;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;

@Component
public class AutoCommandCircuitBreaker implements CommandOutcomeListener {

    private record BreakerState(
            long armEpoch,
            Instant armedAt,
            int consecutiveAutoFailures,
            boolean circuitOpen) {}

    private final BatchRunJdbcRepository batchRepository;
    private final CommandAuditLogRepository auditRepository;
    private final RecipeProperties properties;
    private final BatchStreamSink batchStreamSink;
    private final Executor tripExecutor;
    private final Clock clock;
    private final RecipeMetrics recipeMetrics;
    private final ConcurrentHashMap<UUID, BreakerState> stateByBatch = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<UUID, Object> locks = new ConcurrentHashMap<>();

    public AutoCommandCircuitBreaker(
            BatchRunJdbcRepository batchRepository,
            CommandAuditLogRepository auditRepository,
            RecipeProperties properties,
            @Lazy BatchStreamSink batchStreamSink,
            @Qualifier("recipeCircuitTripExecutor") Executor tripExecutor,
            Clock clock,
            RecipeMetrics recipeMetrics) {
        this.batchRepository = batchRepository;
        this.auditRepository = auditRepository;
        this.properties = properties;
        this.batchStreamSink = batchStreamSink;
        this.tripExecutor = tripExecutor;
        this.clock = clock;
        this.recipeMetrics = recipeMetrics;
    }

    public boolean isOpen(UUID batchRunId) {
        BreakerState state = stateByBatch.get(batchRunId);
        return state != null && state.circuitOpen();
    }

    public int consecutiveFailures(UUID batchRunId) {
        BreakerState state = stateByBatch.get(batchRunId);
        return state == null ? 0 : state.consecutiveAutoFailures();
    }

    public void reconcileBatch(UUID batchRunId) {
        hydrateFromDb(batchRunId);
    }

    public void armBatch(UUID batchRunId, long armEpoch, Instant armedAt) {
        synchronized (lockFor(batchRunId)) {
            stateByBatch.put(batchRunId, new BreakerState(armEpoch, armedAt, 0, false));
        }
    }

    @Override
    public void onCommandTerminalOutcome(CommandOutcomeEvent event) {
        if (event.batchRunId() == null) {
            return;
        }
        UUID batchRunId = event.batchRunId();
        synchronized (lockFor(batchRunId)) {
            BreakerState state = stateByBatch.get(batchRunId);
            if (state == null) {
                tripExecutor.execute(() -> hydrateFromDb(batchRunId));
                return;
            }
            if (event.commandCreatedAt() != null
                    && event.commandCreatedAt().truncatedTo(ChronoUnit.MICROS).isBefore(state.armedAt())) {
                return;
            }
            int failures = state.consecutiveAutoFailures();
            boolean open = state.circuitOpen();
            if (event.status() == CommandStatus.ACKED) {
                failures = 0;
            } else if (isFailure(event.status())) {
                failures++;
            }
            if (failures >= properties.getRule().getCircuitBreakerThreshold()) {
                open = true;
                long epoch = state.armEpoch();
                BreakerState updated = new BreakerState(state.armEpoch(), state.armedAt(), failures, true);
                stateByBatch.put(batchRunId, updated);
                tripExecutor.execute(() -> persistTrip(batchRunId, epoch, event));
            } else {
                stateByBatch.put(
                        batchRunId, new BreakerState(state.armEpoch(), state.armedAt(), failures, open));
            }
        }
    }

    private void persistTrip(UUID batchRunId, long epoch, CommandOutcomeEvent event) {
        int rows = batchRepository.tripAutoCircuitIfArmed(batchRunId, epoch);
        if (rows == 1) {
            BatchRun batch = batchRepository.findById(batchRunId).orElse(null);
            if (batch != null && recipeMetrics != null) {
                recipeMetrics.recordAutoCircuitTrip(batch.siteId(), batch.lineId());
                batchStreamSink.publishBatchEvent(BatchStreamEvent.autoCircuitOpen(
                        batch.siteId(),
                        batch.lineId(),
                        batchRunId,
                        clock.instant(),
                        new BatchStreamEvent.CircuitBreakerPayload(
                                event.recipeRuleId(),
                                null,
                                event.commandId(),
                                properties.getRule().getCircuitBreakerThreshold(),
                                properties.getRule().getCircuitBreakerThreshold(),
                                "consecutive auto command failures")));
            }
        }
    }

    void hydrateFromDb(UUID batchRunId) {
        BatchRun batch = batchRepository.findById(batchRunId).orElse(null);
        if (batch == null) {
            return;
        }
        Instant armedAt = batch.autoCommandArmedAt() == null ? Instant.EPOCH : batch.autoCommandArmedAt();
        List<CommandAuditLog> terminals = auditRepository.findRecipeAutoTerminalSince(
                batchRunId, armedAt, PageRequest.of(0, properties.getRule().getCircuitBreakerThreshold()));
        int trailingFailures = 0;
        for (CommandAuditLog log : terminals) {
            if (log.getStatus() == CommandStatus.ACKED) {
                trailingFailures = 0;
            } else if (isFailure(log.getStatus())) {
                trailingFailures++;
            }
        }
        synchronized (lockFor(batchRunId)) {
            BreakerState existing = stateByBatch.get(batchRunId);
            long dbEpoch = batch.autoCommandArmEpoch();
            if (existing != null && existing.armEpoch() > dbEpoch) {
                return;
            }
            boolean open = batch.autoCircuitOpen()
                    || trailingFailures >= properties.getRule().getCircuitBreakerThreshold();
            int failures = existing == null
                    ? trailingFailures
                    : Math.max(existing.consecutiveAutoFailures(), trailingFailures);
            if (existing != null && existing.circuitOpen()) {
                open = true;
            }
            stateByBatch.put(
                    batchRunId,
                    new BreakerState(dbEpoch, armedAt, failures, open));
            if (!batch.autoCircuitOpen() && failures >= properties.getRule().getCircuitBreakerThreshold()) {
                persistTrip(batchRunId, dbEpoch, new CommandOutcomeEvent(null, batchRunId, null, null, null, null));
            }
        }
    }

    private static boolean isFailure(CommandStatus status) {
        return status == CommandStatus.REJECTED_VALIDATION
                || status == CommandStatus.REJECTED_INTERLOCK
                || status == CommandStatus.FAILED_EDGE
                || status == CommandStatus.TIMEOUT;
    }

    private Object lockFor(UUID batchRunId) {
        return locks.computeIfAbsent(batchRunId, id -> new Object());
    }
}