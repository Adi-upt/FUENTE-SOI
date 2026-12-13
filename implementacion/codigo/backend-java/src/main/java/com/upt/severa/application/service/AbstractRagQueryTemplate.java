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
        String requestedFolder = (context.folder() == null) ? "" : context.folder().trim();
        if (!requestedFolder.isEmpty() && !"ALL".equalsIgnoreCase(requestedFolder)) {
            String targetFolder = requestedFolder;
            activeDocs = activeDocs.stream()
                    .filter(d -> d.getFolder().equalsIgnoreCase(targetFolder))
                    .toList();
        }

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

        if (isGreetingOrHelpRequest(qLower)) {
            String guideMsg = buildGreetingOrHelpMessage(activeDocs.size(), authenticated, actor);
            List<TraceStep> guideSteps = buildTraceSteps(activeDocs.size(), null, false, false, false);
            recordAudit(actor, "ASSISTANT_GUIDE", "docs=" + activeDocs.size());
            return new QueryResult(
                    guideMsg, false, List.of(), null, "assistant-guide", 0, 0, "none", guideSteps, false
            );
        }

        if (isFarewellOrThanks(qLower)) {
            String courtesyMsg = "Con gusto. Si tienes otra duda sobre los manuales técnicos oficiales, el calendario académico"
                    + (authenticated ? " o tu horario y trámites" : "")
                    + ", escríbela aquí.";
            List<TraceStep> courtesySteps = buildTraceSteps(activeDocs.size(), null, false, false, false);
            recordAudit(actor, "ASSISTANT_COURTESY", "farewell_or_thanks");
            return new QueryResult(
                    courtesyMsg, false, List.of(), null, "assistant-courtesy", 0, 0, "none", courtesySteps, false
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

    private static String normalizeShortQuery(String q) {
        if (q == null) {
            return "";
        }
        return q.replaceAll("[¿?¡!.,;:]+", " ")
                .replaceAll("\\s+", " ")
                .trim();
    }

    protected static boolean isGreetingOrHelpRequest(String q) {
        String norm = normalizeShortQuery(q);
        if (norm.isEmpty() || norm.length() > 60) {
            return false;
        }
        Set<String> greetings = Set.of(
                "hola", "hola que tal", "hola qué tal", "buenos dias", "buenos días",
                "buenas tardes", "buenas noches", "buenas", "que tal", "qué tal",
                "saludos", "hey", "hi", "hello"
        );
        if (greetings.contains(norm)) {
            return true;
        }
        Set<String> helpExact = Set.of(
                "ayuda", "help", "opciones", "menu", "menú",
                "que haces", "qué haces", "como funcionas", "cómo funcionas",
                "para que sirves", "para qué sirves"
        );
        if (helpExact.contains(norm)) {
            return true;
        }
        return (norm.contains("que puedes hacer") || norm.contains("qué puedes hacer")
                || norm.contains("en que me puedes ayudar") || norm.contains("en qué me puedes ayudar")
                || norm.contains("en que puedes ayudar") || norm.contains("en qué puedes ayudar")
                || norm.contains("que temas") || norm.contains("qué temas")
                || norm.contains("como te uso") || norm.contains("cómo te uso"))
                && !norm.contains("nist") && !norm.contains("spring") && !norm.contains("wireguard")
                && !norm.contains("linux") && !norm.contains("debian") && !norm.contains("docker")
                && !norm.contains("owasp") && !norm.contains("firewall") && !norm.contains("postgres");
    }

    protected static boolean isFarewellOrThanks(String q) {
        String norm = normalizeShortQuery(q);
        if (norm.isEmpty() || norm.length() > 40) {
            return false;
        }
        return Set.of(
                "gracias", "muchas gracias", "ok gracias", "vale gracias", "listo gracias",
                "adios", "adiós", "hasta luego", "nos vemos", "chao", "bye", "ok", "listo"
        ).contains(norm);
    }

    private static String buildGreetingOrHelpMessage(int activeDocCount, boolean authenticated, String actor) {
        String docLabel = activeDocCount == 1 ? "1 manual técnico oficial" : activeDocCount + " manuales técnicos oficiales";
        return "Hola" + (authenticated ? " **" + actor + "**" : "") + ", soy el **Asistente Virtual de la UPT**. "
                + "Puedo ayudarte sin inventar respuestas con lo siguiente:\n\n"
                + "- **Manuales técnicos oficiales (" + docLabel + ")**: respondo dudas sobre Spring Boot, WireGuard, Linux/Debian, redes, seguridad NIST/OWASP y bases de datos citando documento y página.\n"
                + "- **Catálogo y calendario académico**: consulta los manuales cargados en el índice y las fechas del ciclo vigente.\n"
                + (authenticated
                    ? "- **Tu información académica**: consulta tu horario de clases y el estado de tus trámites vigentes.\n"
                    : "- **Consultas académicas personales**: inicia sesión desde **Ingresar** para ver tu horario o trámites.\n")
                + "- **Atención humana**: si prefieres o si no hay evidencia suficiente, puedes solicitar derivación con un asesor.\n\n"
                + "**Ejemplos que puedes probar:**\n"
                + "- ¿Qué propiedad de Spring Boot cambia el puerto HTTP del servidor embebido?\n"
                + "- ¿Sobre qué protocolo de transporte encapsula WireGuard los paquetes cifrados?\n"
                + "- ¿Qué manuales técnicos están disponibles?\n"
                + "- ¿Cuál es el calendario académico vigente?";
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
