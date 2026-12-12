package com.upt.severa.infrastructure.adapter.out.ai.circuit;

import com.upt.severa.infrastructure.adapter.out.ai.AiCircuitBreaker;

/**
 * Patrón de diseño State: define el comportamiento de cada estado del Circuit Breaker.
 */
public interface CircuitState {
    String name();

    boolean allowPrimary(AiCircuitBreaker context);

    void onSuccess(AiCircuitBreaker context);

    void onFailure(AiCircuitBreaker context);
}
