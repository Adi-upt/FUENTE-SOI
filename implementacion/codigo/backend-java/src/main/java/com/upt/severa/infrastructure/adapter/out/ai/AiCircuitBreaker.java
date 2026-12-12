package com.upt.severa.infrastructure.adapter.out.ai;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Máquina de estados thread-safe para Circuit Breaker (CLOSED -> OPEN -> HALF_OPEN).
 */
public class AiCircuitBreaker {

    public enum State {
        CLOSED,
        OPEN,
        HALF_OPEN
    }

    private final int failureThreshold;
    private final long openDurationMs;
    private final AtomicReference<State> state = new AtomicReference<>(State.CLOSED);
    private final AtomicInteger consecutiveFailures = new AtomicInteger(0);
    private final AtomicLong openedAtMs = new AtomicLong(0L);

    public AiCircuitBreaker(int failureThreshold, long openDurationMs) {
        this.failureThreshold = Math.max(1, failureThreshold);
        this.openDurationMs = Math.max(1000L, openDurationMs);
    }

    public synchronized boolean allowPrimaryAttempt() {
        State current = state.get();
        if (current == State.CLOSED) {
            return true;
        }
        if (current == State.OPEN) {
            long elapsed = System.currentTimeMillis() - openedAtMs.get();
            if (elapsed >= openDurationMs) {
                state.set(State.HALF_OPEN);
                return true;
            }
            return false;
        }
        // HALF_OPEN: permite sonda única
        return true;
    }

    public synchronized void recordSuccess() {
        consecutiveFailures.set(0);
        state.set(State.CLOSED);
    }

    public synchronized void recordFailure() {
        int fails = consecutiveFailures.incrementAndGet();
        State current = state.get();
        if (current == State.HALF_OPEN || fails >= failureThreshold) {
            state.set(State.OPEN);
            openedAtMs.set(System.currentTimeMillis());
        }
    }

    public State getState() {
        State current = state.get();
        if (current == State.OPEN && (System.currentTimeMillis() - openedAtMs.get()) >= openDurationMs) {
            return State.HALF_OPEN;
        }
        return current;
    }

    public int getConsecutiveFailures() {
        return consecutiveFailures.get();
    }
}
