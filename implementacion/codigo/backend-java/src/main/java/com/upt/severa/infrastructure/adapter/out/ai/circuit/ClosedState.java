package com.upt.severa.infrastructure.adapter.out.ai.circuit;

import com.upt.severa.infrastructure.adapter.out.ai.AiCircuitBreaker;

/**
 * Estado CLOSED: operación normal enviando consultas al nodo principal ProjectSevera.
 */
public class ClosedState implements CircuitState {

    @Override
    public String name() {
        return "CLOSED";
    }

    @Override
    public boolean allowPrimary(AiCircuitBreaker context) {
        return true;
    }

    @Override
    public void onSuccess(AiCircuitBreaker context) {
        context.resetFailures();
    }

    @Override
    public void onFailure(AiCircuitBreaker context) {
        int failures = context.incrementFailures();
        if (failures >= context.getFailureThreshold()) {
            context.transitionTo(new OpenState(System.currentTimeMillis()));
        }
    }
}
