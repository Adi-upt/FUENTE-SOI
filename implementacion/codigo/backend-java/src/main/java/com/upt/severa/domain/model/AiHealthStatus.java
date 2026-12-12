package com.upt.severa.domain.model;

/**
 * Estado de disponibilidad del motor IA ProjectSevera.
 */
public record AiHealthStatus(
        boolean up,
        String service,
        String llmProvider,
        boolean llmReachable,
        int documentCount,
        int chunkCount,
        String indexGeneration
) {
}
