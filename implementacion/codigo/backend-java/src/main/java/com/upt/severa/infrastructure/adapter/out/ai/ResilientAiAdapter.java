package com.upt.severa.infrastructure.adapter.out.ai;

import com.upt.severa.application.port.out.AiProcessingPort;
import com.upt.severa.application.port.out.AuditLogPort;
import com.upt.severa.domain.exception.AiEngineUnavailableException;
import com.upt.severa.domain.exception.InvalidDocumentException;
import com.upt.severa.domain.model.AiHealthStatus;
import com.upt.severa.domain.model.Document;
import com.upt.severa.domain.model.McpToolResult;
import com.upt.severa.domain.model.QueryResult;
import com.upt.severa.infrastructure.adapter.out.ai.strategy.AiProviderStrategy;

import java.util.List;

/**
 * Adaptador resiliente que combina Circuit Breaker (patrón State) y estrategias intercambiables (patrón Strategy)
 * entre ProjectSevera y el motor de respaldo API sin modificar el dominio ni los casos de uso.
 */
public class ResilientAiAdapter implements AiProcessingPort {

    private final AiProviderStrategy primaryStrategy;
    private final AiProviderStrategy fallbackStrategy;
    private final boolean fallbackEnabled;
    private final AiCircuitBreaker circuitBreaker;
    private final AuditLogPort auditLogPort;

    public ResilientAiAdapter(
            AiProviderStrategy primaryStrategy,
            AiProviderStrategy fallbackStrategy,
            boolean fallbackEnabled,
            AiCircuitBreaker circuitBreaker,
            AuditLogPort auditLogPort
    ) {
        this.primaryStrategy = primaryStrategy;
        this.fallbackStrategy = fallbackStrategy;
        this.fallbackEnabled = fallbackEnabled;
        this.circuitBreaker = circuitBreaker;
        this.auditLogPort = auditLogPort;
    }

    @Override
    public AiHealthStatus healthCheck() {
        if (!fallbackEnabled) {
            AiHealthStatus h = primaryStrategy.healthCheck();
            if (!h.up()) {
                circuitBreaker.recordFailure();
            } else {
                circuitBreaker.recordSuccess();
            }
            return new AiHealthStatus(
                    h.up(), h.service(), h.llmProvider(), h.llmReachable(),
                    h.documentCount(), h.chunkCount(), h.indexGeneration(),
                    circuitBreaker.getStateName(), primaryStrategy.getStrategyName()
            );
        }

        if (circuitBreaker.allowPrimaryAttempt()) {
            AiHealthStatus primaryHealth = primaryStrategy.healthCheck();
            if (primaryHealth.up()) {
                circuitBreaker.recordSuccess();
                return new AiHealthStatus(
                        true, primaryHealth.service(), primaryHealth.llmProvider(), primaryHealth.llmReachable(),
                        primaryHealth.documentCount(), primaryHealth.chunkCount(), primaryHealth.indexGeneration(),
                        circuitBreaker.getStateName(), primaryStrategy.getStrategyName()
                );
            }
            circuitBreaker.recordFailure();
            auditLogPort.record("CIRCUIT_BREAKER", "system", circuitBreaker.getStateName(),
                    "ProjectSevera no responde en healthCheck; conmutando a estrategia de respaldo.");
        }

        AiHealthStatus fb = fallbackStrategy.healthCheck();
        return new AiHealthStatus(
                fb.up(), fb.service(), fb.llmProvider(), fb.llmReachable(),
                fb.documentCount(), fb.chunkCount(), fb.indexGeneration(),
                circuitBreaker.getStateName(), fallbackStrategy.getStrategyName()
        );
    }

    @Override
    public int indexDocument(Document document, byte[] pdfBytes) {
        if (!fallbackEnabled) {
            return primaryStrategy.indexDocument(document, pdfBytes);
        }

        int fallbackChunks = -1;
        RuntimeException fallbackError = null;
        try {
            fallbackChunks = fallbackStrategy.indexDocument(document, pdfBytes);
        } catch (InvalidDocumentException ex) {
            throw ex;
        } catch (RuntimeException ex) {
            fallbackError = ex;
        }

        if (circuitBreaker.allowPrimaryAttempt()) {
            try {
                int primaryChunks = primaryStrategy.indexDocument(document, pdfBytes);
                circuitBreaker.recordSuccess();
                return primaryChunks;
            } catch (InvalidDocumentException ex) {
                throw ex;
            } catch (RuntimeException ex) {
                circuitBreaker.recordFailure();
                auditLogPort.record("CIRCUIT_BREAKER", "system", circuitBreaker.getStateName(),
                        "Indexación en ProjectSevera falló; conservando índice en estrategia de respaldo.");
                if (fallbackChunks >= 0) {
                    return fallbackChunks;
                }
                throw ex;
            }
        }

        if (fallbackChunks >= 0) {
            return fallbackChunks;
        }
        throw fallbackError != null
                ? fallbackError
                : new AiEngineUnavailableException("Ninguna estrategia IA pudo indexar el documento.");
    }

    @Override
    public void deleteDocument(String documentId, int version) {
        if (!fallbackEnabled) {
            primaryStrategy.deleteDocument(documentId, version);
            return;
        }

        RuntimeException primaryErr = null;
        if (circuitBreaker.allowPrimaryAttempt()) {
            try {
                primaryStrategy.deleteDocument(documentId, version);
                circuitBreaker.recordSuccess();
            } catch (RuntimeException ex) {
                circuitBreaker.recordFailure();
                primaryErr = ex;
            }
        }

        try {
            fallbackStrategy.deleteDocument(documentId, version);
        } catch (RuntimeException ex) {
            if (primaryErr != null) {
                throw primaryErr;
            }
            throw ex;
        }
    }

    @Override
    public QueryResult query(String question, List<Document> activeDocuments, int topK, McpToolResult mcpContext) {
        if (!fallbackEnabled) {
            try {
                QueryResult res = primaryStrategy.query(question, activeDocuments, topK, mcpContext);
                circuitBreaker.recordSuccess();
                return res;
            } catch (RuntimeException ex) {
                circuitBreaker.recordFailure();
                throw ex;
            }
        }

        if (circuitBreaker.allowPrimaryAttempt()) {
            try {
                QueryResult res = primaryStrategy.query(question, activeDocuments, topK, mcpContext);
                circuitBreaker.recordSuccess();
                return res;
            } catch (RuntimeException ex) {
                circuitBreaker.recordFailure();
                auditLogPort.record("CIRCUIT_BREAKER", "system", circuitBreaker.getStateName(),
                        "ProjectSevera falló en consulta; ejecutando estrategia de respaldo.");
            }
        }

        QueryResult fb = fallbackStrategy.query(question, activeDocuments, topK, mcpContext);
        String annotatedModel = fb.modelUsed() + " [Respaldo · Circuit " + circuitBreaker.getStateName() + "]";
        return new QueryResult(
                fb.answer(),
                fb.insufficientEvidence(),
                fb.citations(),
                fb.mcpData(),
                annotatedModel,
                fb.retrievalMs(),
                fb.generationMs(),
                fb.indexGeneration(),
                fb.traceSteps(),
                fb.suggestHumanHandoff()
        );
    }

    public AiCircuitBreaker.State getCircuitState() {
        return circuitBreaker.getState();
    }
}
