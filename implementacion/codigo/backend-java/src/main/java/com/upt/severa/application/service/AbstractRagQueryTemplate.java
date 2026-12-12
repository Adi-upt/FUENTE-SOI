package com.upt.severa.application.service;

import com.upt.severa.domain.model.Citation;
import com.upt.severa.domain.model.ConversationContext;
import com.upt.severa.domain.model.Document;
import com.upt.severa.domain.model.McpToolResult;
import com.upt.severa.domain.model.QueryResult;
import com.upt.severa.domain.model.TraceStep;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Patrón de diseño Template Method: fija de forma invariante el flujo seguro
 * de validación, recuperación documental, extensión MCP, verificación de citas y auditoría.
 */
public abstract class AbstractRagQueryTemplate {

    public final QueryResult execute(ConversationContext context) {
        validateContext(context);

        int topK = context.topK() <= 0 ? 5 : Math.min(context.topK(), 10);
        String actor = (context.actor() == null || context.actor().isBlank()) ? "public-user" : context.actor();
        boolean authenticated = !"public-user".equalsIgnoreCase(actor) && !"anonymous".equalsIgnoreCase(actor);
        String qLower = context.question().toLowerCase(Locale.ROOT);
        boolean asksForHuman = wantsHumanHandoff(qLower);

        List<Document> activeDocs = loadActiveDocuments();

        if (asksForIdentity(qLower)) {
            String idMsg = authenticated
                    ? "Has iniciado sesión como **" + actor + "** en el Portal Académico de la UPT. Puedes consultar tu horario, tus trámites o los manuales oficiales."
                    : "Actualmente navegas como **usuario público (invitado)**. Puedes consultar manuales oficiales y calendario académico, o iniciar sesión desde el botón **Ingresar** para ver tu horario y trámites personales.";
            List<TraceStep> idSteps = buildTraceSteps(activeDocs.size(), null, false, false, false);
            recordAudit(actor, "SESSION_IDENTITY", "authenticated=" + authenticated);
            return new QueryResult(
                    idMsg, false, List.of(), null, "session-identity", 0, 0, "none", idSteps, false
            );
        }

        if (asksForHuman) {
            List<TraceStep> handoffSteps = buildTraceSteps(activeDocs.size(), null, false, false, true);
            recordAudit(actor, "HUMAN_HANDOFF_SUGGESTED", "direct_request");
            return new QueryResult(
                    "Con gusto puedo derivarte con un asesor de la Universidad Privada de Tacna. "
                            + "Confirma la solicitud de atención abajo para registrar tu caso.",
                    false, List.of(), null, "human-handoff", 0, 0, "none", handoffSteps, true
            );
        }

        if ((asksAboutSchedule(qLower) || asksAboutTramites(qLower)) && !authenticated) {
            List<TraceStep> authBlockedSteps = buildTraceSteps(activeDocs.size(), null, false, true, false);
            return new QueryResult(
                    "Para consultar tu horario o el estado de tus trámites personales debes iniciar sesión con tu cuenta institucional.",
                    true, List.of(), null, "access-control", 0, 0, "none", authBlockedSteps, false
            );
        }

        McpToolResult mcpData = resolveAuthorizedMcp(qLower, actor, authenticated);

        if (activeDocs.isEmpty()) {
            if (mcpData != null) {
                List<TraceStep> mcpOnlySteps = buildTraceSteps(0, mcpData, true, false, asksForHuman);
                recordAudit(actor, "ANSWERED_MCP_ONLY", "tool=" + mcpData.toolName());
                return new QueryResult(
                        mcpData.summary(), false, List.of(), mcpData, "mcp-readonly",
                        0, 0, "none", mcpOnlySteps, asksForHuman
                );
            }
            List<TraceStep> emptySteps = buildTraceSteps(0, null, false, false, true);
            return new QueryResult(
                    "No encontré documentos oficiales indexados para responder esa consulta y no voy a inventar información. Puedo registrar una solicitud para que te atienda una persona.",
                    true, List.of(), null, "none", 0, 0, "none", emptySteps, true
            );
        }

        QueryResult raw = runAiProcessing(context.question(), activeDocs, topK, mcpData);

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
                activeDocs.size(), mcpData, !verifiedCitations.isEmpty() || mcpData != null, false, suggestHandoff
        );

        recordAudit(
                actor,
                insufficient ? "ABSTAINED" : "ANSWERED",
                "citations=" + verifiedCitations.size() + ",mcp=" + (mcpData != null ? mcpData.toolName() : "none")
        );

        return new QueryResult(
                finalAnswer, insufficient, verifiedCitations, mcpData, raw.modelUsed(),
                raw.retrievalMs(), raw.generationMs(), raw.indexGeneration(), traceSteps, suggestHandoff
        );
    }

    private void validateContext(ConversationContext context) {
        if (context == null || context.question() == null || context.question().isBlank()) {
            throw new IllegalArgumentException("La pregunta no puede estar vacía.");
        }
    }

    protected abstract List<Document> loadActiveDocuments();

    protected abstract McpToolResult resolveAuthorizedMcp(String qLower, String actor, boolean authenticated);

    protected abstract QueryResult runAiProcessing(
            String question, List<Document> activeDocuments, int topK, McpToolResult mcpData);

    protected abstract void recordAudit(String actor, String outcome, String detail);

    protected static boolean asksAboutSchedule(String q) {
        return q.contains("mi horario")
                || q.contains("horario de clases")
                || q.contains("mis clases")
                || q.contains("clases tengo")
                || q.contains("clases de hoy")
                || q.contains("clases de mañana")
                || q.contains("clases de manana")
                || q.contains("mi aula")
                || q.contains("curso tengo");
    }

    protected static boolean asksAboutTramites(String q) {
        return q.contains("trámite") || q.contains("tramite") || q.contains("mi constancia") || q.contains("mi beca") || q.contains("trm-");
    }

    protected static boolean asksForIdentity(String q) {
        return q.contains("quien soy") || q.contains("quién soy") || q.contains("mi usuario") || q.contains("mi cuenta");
    }

    protected static boolean wantsHumanHandoff(String q) {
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
