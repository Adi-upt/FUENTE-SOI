package com.upt.severa.application.service;

import com.upt.severa.application.port.in.AskQuestionUseCase;
import com.upt.severa.application.port.in.QueryMcpToolUseCase;
import com.upt.severa.application.port.out.AiProcessingPort;
import com.upt.severa.application.port.out.AuditLogPort;
import com.upt.severa.application.port.out.DocumentRepositoryPort;
import com.upt.severa.domain.model.AiHealthStatus;
import com.upt.severa.domain.model.ConversationContext;
import com.upt.severa.domain.model.Document;
import com.upt.severa.domain.model.McpToolResult;
import com.upt.severa.domain.model.QueryResult;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Implementación concreta del Template Method RAG + MCP.
 */
public class AskQuestionService extends AbstractRagQueryTemplate implements AskQuestionUseCase {

    private static final Pattern TRAMITE_CODE_EXTRACT = Pattern.compile("\\b(TRM-\\d{4}-\\d{3})\\b", Pattern.CASE_INSENSITIVE);

    private final AiProcessingPort aiProcessingPort;
    private final DocumentRepositoryPort documentRepositoryPort;
    private final QueryMcpToolUseCase mcpToolUseCase;
    private final AuditLogPort auditLogPort;

    public AskQuestionService(
            AiProcessingPort aiProcessingPort,
            DocumentRepositoryPort documentRepositoryPort,
            QueryMcpToolUseCase mcpToolUseCase,
            AuditLogPort auditLogPort
    ) {
        this.aiProcessingPort = aiProcessingPort;
        this.documentRepositoryPort = documentRepositoryPort;
        this.mcpToolUseCase = mcpToolUseCase;
        this.auditLogPort = auditLogPort;
    }

    @Override
    public QueryResult ask(ConversationContext context) {
        return execute(context);
    }

    @Override
    public AiHealthStatus checkAiHealth() {
        return aiProcessingPort.healthCheck();
    }

    @Override
    protected List<Document> loadActiveDocuments() {
        return documentRepositoryPort.findAll().stream()
                .filter(Document::isActive)
                .toList();
    }

    @Override
    protected McpToolResult resolveAuthorizedMcp(String q, String actor, boolean authenticated) {
        if (authenticated && asksAboutSchedule(q)) {
            return mcpToolUseCase.invokeTool("getStudentSchedule", Map.of(), actor, true);
        }
        if (authenticated && asksAboutTramites(q)) {
            Matcher matcher = TRAMITE_CODE_EXTRACT.matcher(q);
            if (matcher.find()) {
                return mcpToolUseCase.invokeTool("getStudentTramites",
                        Map.of("code", matcher.group(1).toUpperCase(Locale.ROOT)), actor, true);
            }
            return mcpToolUseCase.invokeTool("getStudentTramites", Map.of(), actor, true);
        }
        if (q.contains("calendario") || q.contains("fecha limite") || q.contains("fecha límite") || q.contains("proximo evento") || q.contains("próximo evento")) {
            return mcpToolUseCase.invokeTool("getAcademicCalendar", Map.of(), actor, authenticated);
        }
        if (q.contains("estado del indice") || q.contains("estado del índice") || q.contains("indexacion")
                || q.contains("indexación") || q.contains("cuantos documentos") || q.contains("cuántos documentos")
                || q.contains("que pdf") || q.contains("qué pdf") || q.contains("los pdf")
                || q.contains("que documentos") || q.contains("qué documentos")
                || q.contains("documentos cargados") || q.contains("manuales cargados")
                || q.contains("manuales disponibles") || q.contains("manuales tecnicos")
                || q.contains("manuales técnicos") || q.contains("lista de documentos")
                || q.contains("catalogo") || q.contains("catálogo")) {
            return mcpToolUseCase.invokeTool("getDocumentIndexStatus", Map.of(), actor, authenticated);
        }
        if (q.contains("estado de severa") || q.contains("estado del motor") || q.contains("ai-engine")) {
            return mcpToolUseCase.invokeTool("getServiceStatus", Map.of("service", "ai-engine"), actor, authenticated);
        }
        if (q.contains("estado del backend") || q.contains("estado del servicio")) {
            return mcpToolUseCase.invokeTool("getServiceStatus", Map.of("service", "backend"), actor, authenticated);
        }
        return null;
    }

    @Override
    protected QueryResult runAiProcessing(
            String question, List<Document> activeDocuments, int topK, McpToolResult mcpData) {
        return aiProcessingPort.query(question, activeDocuments, topK, mcpData);
    }

    @Override
    protected void recordAudit(String actor, String outcome, String detail) {
        auditLogPort.record("CHAT_QUERY", actor, outcome, detail);
    }
}
