package com.upt.severa.infrastructure.adapter.out.ai.circuit;

import com.upt.severa.infrastructure.adapter.out.ai.AiCircuitBreaker;

/**
 * Estado OPEN: rechaza intentos al nodo caído en O(1) para ganar rendimiento
 * y pasa a HALF_OPEN al expirar el tiempo de espera.
 */
public class OpenState implements CircuitState {

    private final long openedAtMs;

    public OpenState(long openedAtMs) {
        this.openedAtMs = openedAtMs;
    }

    @Override
    public String name() {
        return "OPEN";
    }

    public boolean isCooldownElapsed(long openDurationMs) {
        return (System.currentTimeMillis() - openedAtMs) >= openDurationMs;
    }

    @Override
    public boolean allowPrimary(AiCircuitBreaker context) {
        if (isCooldownElapsed(context.getOpenDurationMs())) {
            context.transitionTo(new HalfOpenState());
            return true;
        }
        return false;
    }

    @Override
    public void onSuccess(AiCircuitBreaker context) {
        context.resetFailures();
        context.transitionTo(new ClosedState());
    }

    @Override
    public void onFailure(AiCircuitBreaker context) {
        // Permanece abierto; actualiza marca temporal para reiniciar ventana de enfriamiento
        context.transitionTo(new OpenState(System.currentTimeMillis()));
    }
}
