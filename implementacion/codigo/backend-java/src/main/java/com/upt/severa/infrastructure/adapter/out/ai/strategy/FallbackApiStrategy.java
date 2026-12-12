package com.upt.severa.infrastructure.adapter.out.ai.strategy;

import com.upt.severa.domain.model.AiHealthStatus;
import com.upt.severa.domain.model.Document;
import com.upt.severa.domain.model.McpToolResult;
import com.upt.severa.domain.model.QueryResult;
import com.upt.severa.infrastructure.adapter.out.ai.PythonAiAdapter;

import java.util.List;

/**
 * Estrategia de respaldo: ejecuta RAG mediante motor local/API gratuita cuando Severa está en OPEN.
 */
public class FallbackApiStrategy implements AiProviderStrategy {

    private final PythonAiAdapter adapter;

    public FallbackApiStrategy(PythonAiAdapter adapter) {
        this.adapter = adapter;
    }

    @Override
    public String getStrategyName() {
        return "Respaldo API IA";
    }

    @Override
    public AiHealthStatus healthCheck() {
        return adapter.healthCheck();
    }

    @Override
    public int indexDocument(Document document, byte[] pdfBytes) {
        return adapter.indexDocument(document, pdfBytes);
    }

    @Override
    public void deleteDocument(String documentId, int version) {
        adapter.deleteDocument(documentId, version);
    }

    @Override
    public QueryResult query(String question, List<Document> activeDocuments, int topK, McpToolResult mcpContext) {
        return adapter.query(question, activeDocuments, topK, mcpContext);
    }
}
