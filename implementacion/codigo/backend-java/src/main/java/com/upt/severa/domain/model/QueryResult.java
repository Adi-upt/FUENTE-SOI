package com.upt.severa.domain.model;

import java.util.List;

/**
 * Resultado completo de una consulta RAG, incluyendo citas, extensión MCP, traza y sugerencia de derivación.
 */
public record QueryResult(
        String answer,
        boolean insufficientEvidence,
        List<Citation> citations,
        McpToolResult mcpData,
        String modelUsed,
        long retrievalMs,
        long generationMs,
        String indexGeneration,
        List<TraceStep> traceSteps,
        boolean suggestHumanHandoff
) {
    public QueryResult(
            String answer,
            boolean insufficientEvidence,
            List<Citation> citations,
            McpToolResult mcpData,
            String modelUsed,
            long retrievalMs,
            long generationMs,
            String indexGeneration
    ) {
        this(answer, insufficientEvidence, citations, mcpData, modelUsed, retrievalMs, generationMs, indexGeneration, List.of(), false);
    }
}
