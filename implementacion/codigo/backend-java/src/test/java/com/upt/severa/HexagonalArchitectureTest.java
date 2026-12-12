package com.upt.severa;

import com.upt.severa.application.port.out.AiProcessingPort;
import com.upt.severa.application.port.out.AuditLogPort;
import com.upt.severa.application.port.out.DocumentRepositoryPort;
import com.upt.severa.application.port.out.McpToolPort;
import com.upt.severa.application.service.AskQuestionService;
import com.upt.severa.application.service.QueryMcpToolService;
import com.upt.severa.domain.model.AiHealthStatus;
import com.upt.severa.domain.model.Citation;
import com.upt.severa.domain.model.ConversationContext;
import com.upt.severa.domain.model.Document;
import com.upt.severa.domain.model.DocumentStatus;
import com.upt.severa.domain.model.McpToolResult;
import com.upt.severa.domain.model.QueryResult;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

/**
 * Prueba RNF-08: sustituir PythonAiAdapter por un adaptador simulado sin tocar dominio ni casos de uso.
 */
class HexagonalArchitectureTest {

    @Test
    void rnf08_substitutesAiProcessingPortWithoutTouchingDomainOrUseCases() {
        Document doc = new Document(
                "doc-mock-1", "manual.pdf", "Manual Mock", "doc-mock-1/v1.pdf",
                "abc", 120, 1, DocumentStatus.PROCESADO, 2, Instant.now(), Instant.now(), null, null
        );

        AiProcessingPort simulatedAdapter = new AiProcessingPort() {
            @Override
            public AiHealthStatus healthCheck() {
                return new AiHealthStatus(true, "mock", "mock", true, 1, 2, "mock-gen");
            }

            @Override
            public int indexDocument(Document document, byte[] pdfBytes) {
                return 2;
            }

            @Override
            public void deleteDocument(String documentId, int version) {
            }

            @Override
            public QueryResult query(String question, List<Document> activeDocuments, int topK, McpToolResult mcpContext) {
                return new QueryResult(
                        "Respuesta simulada [1].",
                        false,
                        List.of(new Citation("c1", "doc-mock-1", 1, "Manual Mock", 1, "Texto mock", 0.99)),
                        mcpContext,
                        "mock-llm",
                        1,
                        1,
                        "mock-gen"
                );
            }
        };

        DocumentRepositoryPort inMemoryRepo = new DocumentRepositoryPort() {
            @Override public Document saveNew(Document d, byte[] p) { return d; }
            @Override public Document update(Document d) { return d; }
            @Override public List<Document> findAll() { return List.of(doc); }
            @Override public Optional<Document> findById(String id) { return Optional.of(doc); }
            @Override public Optional<byte[]> readPdfBytes(String id) { return Optional.empty(); }
        };

        AuditLogPort noopAudit = (event, actor, outcome, detail) -> {};
        McpToolPort noopMcp = new McpToolPort() {
            @Override public List<Map<String, Object>> listTools() { return List.of(); }
            @Override public McpToolResult callTool(String toolName, Map<String, Object> arguments, String actor, boolean authenticated) {
                return new McpToolResult(toolName, false, "ok", Map.of());
            }
        };

        AskQuestionService useCase = new AskQuestionService(
                simulatedAdapter,
                inMemoryRepo,
                new QueryMcpToolService(noopMcp, noopAudit),
                noopAudit
        );

        QueryResult result = useCase.ask(new ConversationContext("s1", "Pregunta de prueba", 3, "tester"));
        assertFalse(result.insufficientEvidence());
        assertEquals("mock-llm", result.modelUsed());
        assertEquals(1, result.citations().size());
        assertEquals(5, result.traceSteps().size());
    }
}
