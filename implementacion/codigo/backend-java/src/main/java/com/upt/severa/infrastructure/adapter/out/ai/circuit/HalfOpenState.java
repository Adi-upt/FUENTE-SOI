package com.upt.severa.infrastructure.adapter.out.ai.circuit;

import com.upt.severa.infrastructure.adapter.out.ai.AiCircuitBreaker;

/**
 * Estado HALF_OPEN: ejecuta una sonda única para comprobar si ProjectSevera ya se recuperó.
 */
public class HalfOpenState implements CircuitState {

    @Override
    public String name() {
        return "HALF_OPEN";
    }

    @Override
    public boolean allowPrimary(AiCircuitBreaker context) {
        return true;
    }

    @Override
    public void onSuccess(AiCircuitBreaker context) {
        context.resetFailures();
        context.transitionTo(new ClosedState());
    }

    @Override
    public void onFailure(AiCircuitBreaker context) {
        context.incrementFailures();
        context.transitionTo(new OpenState(System.currentTimeMillis()));
    }
}
