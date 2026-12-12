package com.upt.severa.infrastructure.adapter.out.ai.strategy;

import com.upt.severa.application.port.out.AiProcessingPort;

/**
 * Patrón de diseño Strategy: contrato intercambiable para proveedores de inferencia IA.
 */
public interface AiProviderStrategy extends AiProcessingPort {
    String getStrategyName();
}
