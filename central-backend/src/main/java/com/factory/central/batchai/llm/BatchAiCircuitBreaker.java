package com.factory.central.batchai.llm;

import com.factory.central.batchai.BatchAiProperties;
import com.factory.central.batchai.domain.BatchAiErrorCode;
import com.factory.central.batchai.domain.BatchAiException;
import java.time.Clock;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

@Component
public class BatchAiCircuitBreaker {

    public static final class Permit {
        private final boolean halfOpenProbe;
        private boolean settled;

        private Permit(boolean halfOpenProbe) {
            this.halfOpenProbe = halfOpenProbe;
        }
    }

    private enum State {
        CLOSED,
        OPEN,
        HALF_OPEN
    }

    private final BatchAiProperties properties;
    private final Clock clock;
    private final AtomicReference<State> state = new AtomicReference<>(State.CLOSED);
    private final AtomicInteger consecutiveFailures = new AtomicInteger(0);
    private volatile Instant openUntil = Instant.EPOCH;
    private volatile boolean halfOpenInFlight;

    public BatchAiCircuitBreaker(BatchAiProperties properties, Clock clock) {
        this.properties = properties;
        this.clock = clock;
    }

    public boolean isOpen() {
        State current = state.get();
        if (current == State.OPEN) {
            if (clock.instant().isAfter(openUntil)) {
                state.compareAndSet(State.OPEN, State.HALF_OPEN);
                halfOpenInFlight = false;
                return false;
            }
            return true;
        }
        return false;
    }

    public Permit acquirePermit() {
        if (isOpen() && state.get() == State.OPEN) {
            throw openException();
        }
        if (state.get() == State.HALF_OPEN) {
            synchronized (this) {
                if (halfOpenInFlight) {
                    throw openException();
                }
                halfOpenInFlight = true;
                return new Permit(true);
            }
        }
        return new Permit(false);
    }

    public void recordSuccess(Permit permit) {
        if (permit == null) {
            return;
        }
        permit.settled = true;
        consecutiveFailures.set(0);
        state.set(State.CLOSED);
        if (permit.halfOpenProbe) {
            halfOpenInFlight = false;
        }
    }

    public void recordFailure(Permit permit) {
        if (permit == null) {
            return;
        }
        permit.settled = true;
        int failures = consecutiveFailures.incrementAndGet();
        if (permit.halfOpenProbe || failures >= properties.getCircuitBreaker().getFailureThreshold()) {
            tripOpen();
        }
        if (permit.halfOpenProbe) {
            halfOpenInFlight = false;
        }
    }

    public void releaseIfUnsettled(Permit permit) {
        if (permit == null || permit.settled) {
            return;
        }
        if (permit.halfOpenProbe) {
            synchronized (this) {
                halfOpenInFlight = false;
            }
        }
    }

    private void tripOpen() {
        state.set(State.OPEN);
        openUntil = clock.instant().plusMillis(properties.getCircuitBreaker().getOpenDurationMs());
        consecutiveFailures.set(properties.getCircuitBreaker().getFailureThreshold());
    }

    private static BatchAiException openException() {
        return new BatchAiException(
                BatchAiErrorCode.AI_CIRCUIT_OPEN, "AI suggestion provider circuit is open", HttpStatus.SERVICE_UNAVAILABLE);
    }
}