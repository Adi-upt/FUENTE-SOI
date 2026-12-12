package com.upt.severa.application.port.out;

import com.upt.severa.domain.model.AiHealthStatus;
import com.upt.severa.domain.model.Document;
import com.upt.severa.domain.model.McpToolResult;
import com.upt.severa.domain.model.QueryResult;

import java.util.List;

/**
 * Puerto de salida hacia el motor de IA ProjectSevera (FastAPI + índice vectorial).
 */
public interface AiProcessingPort {
    AiHealthStatus healthCheck();

    int indexDocument(Document document, byte[] pdfBytes);

    void deleteDocument(String documentId, int version);

    QueryResult query(String question, List<Document> activeDocuments, int topK, McpToolResult mcpContext);
}
