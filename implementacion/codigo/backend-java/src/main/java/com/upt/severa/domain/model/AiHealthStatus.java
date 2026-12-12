package com.upt.severa.domain.model;

/**
 * Estado de disponibilidad del motor IA ProjectSevera y del Circuit Breaker.
 */
public record AiHealthStatus(
        boolean up,
        String service,
        String llmProvider,
        boolean llmReachable,
        int documentCount,
        int chunkCount,
        String indexGeneration,
        String circuitState,
        String activeNode
) {
    public AiHealthStatus(
            boolean up,
            String service,
            String llmProvider,
            boolean llmReachable,
            int documentCount,
            int chunkCount,
            String indexGeneration
    ) {
        this(up, service, llmProvider, llmReachable, documentCount, chunkCount, indexGeneration, "CLOSED", "ProjectSevera");
    }
}
