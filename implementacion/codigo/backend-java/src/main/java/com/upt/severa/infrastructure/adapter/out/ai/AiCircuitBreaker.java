package com.upt.severa.infrastructure.adapter.out.ai;

import com.upt.severa.infrastructure.adapter.out.ai.circuit.CircuitState;
import com.upt.severa.infrastructure.adapter.out.ai.circuit.ClosedState;
import com.upt.severa.infrastructure.adapter.out.ai.circuit.HalfOpenState;
import com.upt.severa.infrastructure.adapter.out.ai.circuit.OpenState;

import java.util.concurrent.atomic.AtomicInteger;

/**
 * Contexto del patrón arquitectónico Circuit Breaker implementado mediante el patrón State.
 */
public class AiCircuitBreaker {

    public enum State {
        CLOSED,
        OPEN,
        HALF_OPEN
    }

    private final int failureThreshold;
    private final long openDurationMs;
    private final AtomicInteger consecutiveFailures = new AtomicInteger(0);
    private CircuitState currentState = new ClosedState();

    public AiCircuitBreaker(int failureThreshold, long openDurationMs) {
        this.failureThreshold = Math.max(1, failureThreshold);
        this.openDurationMs = Math.max(1000L, openDurationMs);
    }

    public synchronized boolean allowPrimaryAttempt() {
        return currentState.allowPrimary(this);
    }

    public synchronized void recordSuccess() {
        currentState.onSuccess(this);
    }

    public synchronized void recordFailure() {
        currentState.onFailure(this);
    }

    public synchronized void transitionTo(CircuitState nextState) {
        this.currentState = nextState;
    }

    public int incrementFailures() {
        return consecutiveFailures.incrementAndGet();
    }

    public void resetFailures() {
        consecutiveFailures.set(0);
    }

    public int getFailureThreshold() {
        return failureThreshold;
    }

    public long getOpenDurationMs() {
        return openDurationMs;
    }

    public synchronized CircuitState getCurrentStateObject() {
        if (currentState instanceof OpenState open && open.isCooldownElapsed(openDurationMs)) {
            currentState = new HalfOpenState();
        }
        return currentState;
    }

    public synchronized String getStateName() {
        return getCurrentStateObject().name();
    }

    public synchronized State getState() {
        return State.valueOf(getStateName());
    }

    public int getConsecutiveFailures() {
        return consecutiveFailures.get();
    }
}
