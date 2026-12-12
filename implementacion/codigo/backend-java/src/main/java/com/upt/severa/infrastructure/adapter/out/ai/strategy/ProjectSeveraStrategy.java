package com.upt.severa.infrastructure.adapter.out.ai.strategy;

import com.upt.severa.domain.model.AiHealthStatus;
import com.upt.severa.domain.model.Document;
import com.upt.severa.domain.model.McpToolResult;
import com.upt.severa.domain.model.QueryResult;
import com.upt.severa.infrastructure.adapter.out.ai.PythonAiAdapter;

import java.util.List;

/**
 * Estrategia principal: ejecuta RAG e inferencia local en ProjectSevera (MATTEOXPC vía Tailscale).
 */
public class ProjectSeveraStrategy implements AiProviderStrategy {

    private final PythonAiAdapter adapter;

    public ProjectSeveraStrategy(PythonAiAdapter adapter) {
        this.adapter = adapter;
    }

    @Override
    public String getStrategyName() {
        return "ProjectSevera (MATTEOXPC)";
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
