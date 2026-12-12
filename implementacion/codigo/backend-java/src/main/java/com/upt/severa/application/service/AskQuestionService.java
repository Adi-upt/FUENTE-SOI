package com.upt.severa.application.service;

import com.upt.severa.application.port.in.AskQuestionUseCase;
import com.upt.severa.application.port.in.QueryMcpToolUseCase;
import com.upt.severa.application.port.out.AiProcessingPort;
import com.upt.severa.application.port.out.AuditLogPort;
import com.upt.severa.application.port.out.DocumentRepositoryPort;
import com.upt.severa.domain.model.AiHealthStatus;
import com.upt.severa.domain.model.Citation;
import com.upt.severa.domain.model.ConversationContext;
import com.upt.severa.domain.model.Document;
import com.upt.severa.domain.model.McpToolResult;
import com.upt.severa.domain.model.QueryResult;
import com.upt.severa.domain.model.TraceStep;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Orquesta CU-01 (consulta RAG), CU-03 (extensión MCP de solo lectura) y la traza verificable de 5 pasos.
 */
public class AskQuestionService implements AskQuestionUseCase {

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
        if (context == null || context.question() == null || context.question().isBlank()) {
            throw new IllegalArgumentException("La pregunta no puede estar vacía.");
        }

        int topK = context.topK() <= 0 ? 5 : Math.min(context.topK(), 10);
        String actor = (context.actor() == null || context.actor().isBlank()) ? "public-user" : context.actor();
        boolean authenticated = !"public-user".equalsIgnoreCase(actor) && !"anonymous".equalsIgnoreCase(actor);
        String qLower = context.question().toLowerCase(Locale.ROOT);
        boolean asksForHuman = wantsHumanHandoff(qLower);

        List<Document> activeDocs = documentRepositoryPort.findAll().stream()
                .filter(Document::isActive)
                .toList();

        boolean requiresPersonalAuth = asksAboutSchedule(qLower) || asksAboutTramites(qLower);
        if (requiresPersonalAuth && !authenticated) {
            List<TraceStep> authBlockedSteps = buildTraceSteps(activeDocs.size(), null, false, true, false);
            return new QueryResult(
                    "Para consultar tu horario o el estado de tus trámites personales debes iniciar sesión con tu cuenta institucional.",
                    true,
                    List.of(),
                    null,
                    "access-control",
                    0,
                    0,
                    "none",
                    authBlockedSteps,
                    false
            );
        }

        McpToolResult mcpData = resolveOptionalMcpTool(qLower, actor, authenticated);

        if (activeDocs.isEmpty()) {
            if (mcpData != null) {
                List<TraceStep> mcpOnlySteps = buildTraceSteps(0, mcpData, true, false, asksForHuman);
                auditLogPort.record("CHAT_QUERY", actor, "ANSWERED_MCP_ONLY", "tool=" + mcpData.toolName());
                return new QueryResult(
                        mcpData.summary(),
                        false,
                        List.of(),
                        mcpData,
                        "mcp-readonly",
                        0,
                        0,
                        "none",
                        mcpOnlySteps,
                        asksForHuman
                );
            }
            List<TraceStep> emptySteps = buildTraceSteps(0, null, false, false, true);
            return new QueryResult(
                    "No encontré documentos oficiales indexados para responder esa consulta y no voy a inventar información. Puedo registrar una solicitud para que te atienda una persona.",
                    true,
                    List.of(),
                    null,
                    "none",
                    0,
                    0,
                    "none",
                    emptySteps,
                    true
            );
        }

        QueryResult raw = aiProcessingPort.query(context.question(), activeDocs, topK, mcpData);

        Set<String> activeIds = activeDocs.stream().map(Document::getDocumentId).collect(Collectors.toSet());
        List<Citation> verifiedCitations = raw.citations().stream()
                .filter(c -> activeIds.contains(c.documentId()))
                .toList();

        boolean insufficient = raw.insufficientEvidence() && mcpData == null;
        boolean suggestHandoff = insufficient || asksForHuman;
        String finalAnswer = raw.answer();
        if (insufficient && !finalAnswer.contains("solicitud")) {
            finalAnswer = "No encontré evidencia suficiente en los documentos oficiales vigentes y no voy a inventarla. "
                    + "Puedo registrar una solicitud para que te atienda una persona.";
        }

        List<TraceStep> traceSteps = buildTraceSteps(
                activeDocs.size(),
                mcpData,
                !verifiedCitations.isEmpty() || mcpData != null,
                false,
                suggestHandoff
        );

        auditLogPort.record(
                "CHAT_QUERY",
                actor,
                insufficient ? "ABSTAINED" : "ANSWERED",
                "citations=" + verifiedCitations.size() + ",mcp=" + (mcpData != null ? mcpData.toolName() : "none")
        );

        return new QueryResult(
                finalAnswer,
                insufficient,
                verifiedCitations,
                mcpData,
                raw.modelUsed(),
                raw.retrievalMs(),
                raw.generationMs(),
                raw.indexGeneration(),
                traceSteps,
                suggestHandoff
        );
    }

    @Override
    public AiHealthStatus checkAiHealth() {
        return aiProcessingPort.healthCheck();
    }

    private McpToolResult resolveOptionalMcpTool(String q, String actor, boolean authenticated) {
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
                || q.contains("indexación") || q.contains("cuantos documentos") || q.contains("cuántos documentos")) {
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

    private static boolean asksAboutSchedule(String q) {
        return q.contains("horario") || q.contains("clases") || q.contains("aula") || q.contains("curso tengo");
    }

    private static boolean asksAboutTramites(String q) {
        return q.contains("trámite") || q.contains("tramite") || q.contains("mi constancia") || q.contains("mi beca") || q.contains("trm-");
    }

    private static boolean wantsHumanHandoff(String q) {
        return q.contains("hablar con una persona") || q.contains("atencion humana") || q.contains("atención humana")
                || q.contains("derivar") || q.contains("asesor");
    }

    private static List<TraceStep> buildTraceSteps(
            int activeDocCount,
            McpToolResult mcpData,
            boolean hasEvidence,
            boolean authBlocked,
            boolean handoffSuggested
    ) {
        List<TraceStep> steps = new ArrayList<>();
        steps.add(new TraceStep(1, "Validación", "Revisa tu pregunta",
                authBlocked ? "Requiere sesión institucional para acceder a datos personales." : "Consulta válida y límites verificados."));
        steps.add(new TraceStep(2, "Documentos", "Busca en documentos oficiales",
                activeDocCount > 0
                        ? "Reúne los fragmentos más útiles entre " + activeDocCount + " PDFs vigentes."
                        : "Sin documentos PDF cargados en el índice aún."));
        steps.add(new TraceStep(3, "Tus datos", "Consulta MCP (solo lectura)",
                mcpData != null
                        ? "Herramienta " + mcpData.toolName() + " ejecutada bajo tu identidad."
                        : "Solo lectura sobre datos autorizados; no consultó datos ajenos."));
        steps.add(new TraceStep(4, "Generación", "Redacta la respuesta",
                hasEvidence
                        ? "Usa únicamente la evidencia encontrada y el resultado MCP."
                        : "Sin sustento suficiente: activa abstención y evita inventar."));
        steps.add(new TraceStep(5, "Verificación", "Verifica antes de enviar",
                handoffSuggested
                        ? "Citas validadas y tarjeta de derivación humana lista para confirmar."
                        : "Las fuentes citadas existen y no hay exposición de datos de terceros."));
        return steps;
    }
}
