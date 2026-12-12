package com.upt.severa.infrastructure.adapter.out.ai;

import com.upt.severa.application.port.out.AiProcessingPort;
import com.upt.severa.application.port.out.AuditLogPort;
import com.upt.severa.domain.exception.AiEngineUnavailableException;
import com.upt.severa.domain.model.AiHealthStatus;
import com.upt.severa.domain.model.Document;
import com.upt.severa.domain.model.McpToolResult;
import com.upt.severa.domain.model.QueryResult;

import java.util.List;

/**
 * Adaptador resiliente con patrón Circuit Breaker entre ProjectSevera (MATTEOXPC)
 * y el motor de respaldo local/API sin modificar la capa de dominio ni aplicación.
 */
public class ResilientAiAdapter implements AiProcessingPort {

    private final AiProcessingPort primary;
    private final AiProcessingPort fallback;
    private final boolean fallbackEnabled;
    private final AiCircuitBreaker circuitBreaker;
    private final AuditLogPort auditLogPort;

    public ResilientAiAdapter(
            AiProcessingPort primary,
            AiProcessingPort fallback,
            boolean fallbackEnabled,
            AiCircuitBreaker circuitBreaker,
            AuditLogPort auditLogPort
    ) {
        this.primary = primary;
        this.fallback = fallback;
        this.fallbackEnabled = fallbackEnabled;
        this.circuitBreaker = circuitBreaker;
        this.auditLogPort = auditLogPort;
    }

    @Override
    public AiHealthStatus healthCheck() {
        if (!fallbackEnabled) {
            AiHealthStatus h = primary.healthCheck();
            if (!h.up()) {
                circuitBreaker.recordFailure();
            } else {
                circuitBreaker.recordSuccess();
            }
            return new AiHealthStatus(
                    h.up(), h.service(), h.llmProvider(), h.llmReachable(),
                    h.documentCount(), h.chunkCount(), h.indexGeneration(),
                    circuitBreaker.getState().name(), "ProjectSevera (MATTEOXPC)"
            );
        }

        if (circuitBreaker.allowPrimaryAttempt()) {
            AiHealthStatus primaryHealth = primary.healthCheck();
            if (primaryHealth.up()) {
                circuitBreaker.recordSuccess();
                return new AiHealthStatus(
                        true, primaryHealth.service(), primaryHealth.llmProvider(), primaryHealth.llmReachable(),
                        primaryHealth.documentCount(), primaryHealth.chunkCount(), primaryHealth.indexGeneration(),
                        circuitBreaker.getState().name(), "ProjectSevera (MATTEOXPC)"
                );
            }
            circuitBreaker.recordFailure();
            auditLogPort.record("CIRCUIT_BREAKER", "system", circuitBreaker.getState().name(),
                    "ProjectSevera no responde en healthCheck; conmutando a respaldo.");
        }

        AiHealthStatus fb = fallback.healthCheck();
        return new AiHealthStatus(
                fb.up(), fb.service(), fb.llmProvider(), fb.llmReachable(),
                fb.documentCount(), fb.chunkCount(), fb.indexGeneration(),
                circuitBreaker.getState().name(), "Respaldo Local/API"
        );
    }

    @Override
    public int indexDocument(Document document, byte[] pdfBytes) {
        if (!fallbackEnabled) {
            return primary.indexDocument(document, pdfBytes);
        }

        int fallbackChunks = -1;
        RuntimeException fallbackError = null;
        try {
            fallbackChunks = fallback.indexDocument(document, pdfBytes);
        } catch (RuntimeException ex) {
            fallbackError = ex;
        }

        if (circuitBreaker.allowPrimaryAttempt()) {
            try {
                int primaryChunks = primary.indexDocument(document, pdfBytes);
                circuitBreaker.recordSuccess();
                return primaryChunks;
            } catch (RuntimeException ex) {
                circuitBreaker.recordFailure();
                auditLogPort.record("CIRCUIT_BREAKER", "system", circuitBreaker.getState().name(),
                        "Indexación en ProjectSevera falló; conservando copia en respaldo.");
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
                : new AiEngineUnavailableException("Ni ProjectSevera ni el motor de respaldo pudieron indexar el PDF.");
    }

    @Override
    public void deleteDocument(String documentId, int version) {
        if (!fallbackEnabled) {
            primary.deleteDocument(documentId, version);
            return;
        }

        RuntimeException primaryErr = null;
        if (circuitBreaker.allowPrimaryAttempt()) {
            try {
                primary.deleteDocument(documentId, version);
                circuitBreaker.recordSuccess();
            } catch (RuntimeException ex) {
                circuitBreaker.recordFailure();
                primaryErr = ex;
            }
        }

        try {
            fallback.deleteDocument(documentId, version);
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
                QueryResult res = primary.query(question, activeDocuments, topK, mcpContext);
                circuitBreaker.recordSuccess();
                return res;
            } catch (RuntimeException ex) {
                circuitBreaker.recordFailure();
                throw ex;
            }
        }

        if (circuitBreaker.allowPrimaryAttempt()) {
            try {
                QueryResult res = primary.query(question, activeDocuments, topK, mcpContext);
                circuitBreaker.recordSuccess();
                return res;
            } catch (RuntimeException ex) {
                circuitBreaker.recordFailure();
                auditLogPort.record("CIRCUIT_BREAKER", "system", circuitBreaker.getState().name(),
                        "ProjectSevera falló en consulta; redirigiendo a motor de respaldo.");
            }
        }

        QueryResult fb = fallback.query(question, activeDocuments, topK, mcpContext);
        String annotatedModel = fb.modelUsed() + " [Respaldo · Circuit " + circuitBreaker.getState().name() + "]";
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
