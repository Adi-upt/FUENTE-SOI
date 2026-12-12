package com.upt.severa.infrastructure.adapter.out.mcp;

import com.upt.severa.application.port.out.AcademicDataPort;
import com.upt.severa.application.port.out.AiProcessingPort;
import com.upt.severa.application.port.out.DocumentRepositoryPort;
import com.upt.severa.domain.exception.UnauthorizedToolException;
import com.upt.severa.domain.model.AiHealthStatus;
import com.upt.severa.domain.model.CalendarEvent;
import com.upt.severa.domain.model.Document;
import com.upt.severa.domain.model.DocumentStatus;
import com.upt.severa.domain.model.ScheduleItem;
import com.upt.severa.domain.model.TramiteItem;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Servidor MCP local de solo lectura (JSON-RPC 2.0: initialize, tools/list, tools/call).
 * Implementa la segunda capa de autorización, identidad verificada y validación estricta de esquemas.
 */
@Component
public class LocalMcpServer {

    private static final Set<String> ALLOWED_SERVICES = Set.of("backend", "ai-engine", "document-index");
    private static final Pattern TRAMITE_CODE_PATTERN = Pattern.compile("^[A-Z0-9-]{3,20}$");

    private final DocumentRepositoryPort documentRepositoryPort;
    private final AiProcessingPort aiProcessingPort;
    private final AcademicDataPort academicDataPort;

    public LocalMcpServer(
            DocumentRepositoryPort documentRepositoryPort,
            AiProcessingPort aiProcessingPort,
            AcademicDataPort academicDataPort
    ) {
        this.documentRepositoryPort = documentRepositoryPort;
        this.aiProcessingPort = aiProcessingPort;
        this.academicDataPort = academicDataPort;
    }

    @SuppressWarnings("unchecked")
    public Map<String, Object> handleJsonRpc(Map<String, Object> request) {
        Object id = request.get("id");
        String method = String.valueOf(request.get("method"));
        Map<String, Object> authContext = (Map<String, Object>) request.getOrDefault("authContext", Map.of());

        return switch (method) {
            case "initialize" -> Map.of(
                    "jsonrpc", "2.0",
                    "id", id != null ? id : 1,
                    "result", Map.of(
                            "protocolVersion", "2025-06-18",
                            "serverInfo", Map.of("name", "severa-readonly-mcp", "version", "1.1.0"),
                            "capabilities", Map.of("tools", Map.of("listChanged", false))
                    )
            );
            case "tools/list" -> Map.of(
                    "jsonrpc", "2.0",
                    "id", id != null ? id : 1,
                    "result", Map.of("tools", toolDefinitions())
            );
            case "tools/call" -> {
                Map<String, Object> params = (Map<String, Object>) request.getOrDefault("params", Map.of());
                String name = String.valueOf(params.get("name"));
                Map<String, Object> args = (Map<String, Object>) params.getOrDefault("arguments", Map.of());
                String actor = String.valueOf(authContext.getOrDefault("actor", "public-user"));
                boolean authenticated = Boolean.TRUE.equals(authContext.get("authenticated"));
                Map<String, Object> result = executeReadOnlyTool(name, args, actor, authenticated);
                yield Map.of("jsonrpc", "2.0", "id", id != null ? id : 1, "result", result);
            }
            default -> throw new UnauthorizedToolException("Método JSON-RPC MCP no permitido: " + method);
        };
    }

    public List<Map<String, Object>> toolDefinitions() {
        return List.of(
                Map.of(
                        "name", "getDocumentIndexStatus",
                        "description", "Consulta el conteo agregado de manuales y reglamentos PDF por estado (solo lectura).",
                        "annotations", Map.of("readOnlyHint", true),
                        "inputSchema", Map.of("type", "object", "properties", Map.of(), "additionalProperties", false)
                ),
                Map.of(
                        "name", "getServiceStatus",
                        "description", "Consulta el estado operativo de un componente permitido (backend, ai-engine, document-index).",
                        "annotations", Map.of("readOnlyHint", true),
                        "inputSchema", Map.of(
                                "type", "object",
                                "properties", Map.of("service", Map.of("type", "string", "enum", List.of("backend", "ai-engine", "document-index"))),
                                "required", List.of("service"),
                                "additionalProperties", false
                        )
                ),
                Map.of(
                        "name", "getAcademicCalendar",
                        "description", "Consulta las fechas oficiales del calendario académico 2026-II (solo lectura).",
                        "annotations", Map.of("readOnlyHint", true),
                        "inputSchema", Map.of("type", "object", "properties", Map.of(), "additionalProperties", false)
                ),
                Map.of(
                        "name", "getStudentSchedule",
                        "description", "Consulta el horario académico del estudiante autenticado (solo lectura).",
                        "annotations", Map.of("readOnlyHint", true),
                        "inputSchema", Map.of("type", "object", "properties", Map.of(), "additionalProperties", false)
                ),
                Map.of(
                        "name", "getStudentTramites",
                        "description", "Consulta el estado de los trámites del estudiante autenticado (solo lectura).",
                        "annotations", Map.of("readOnlyHint", true),
                        "inputSchema", Map.of(
                                "type", "object",
                                "properties", Map.of("code", Map.of("type", "string", "pattern", "^[A-Z0-9-]{3,20}$")),
                                "additionalProperties", false
                        )
                )
        );
    }

    private Map<String, Object> executeReadOnlyTool(String name, Map<String, Object> args, String actor, boolean authenticated) {
        if ("getDocumentIndexStatus".equals(name)) {
            if (args != null && !args.isEmpty()) {
                throw new UnauthorizedToolException("Parámetros adicionales rechazados por el servidor MCP.");
            }
            List<Document> docs = documentRepositoryPort.findAll();
            long pending = docs.stream().filter(d -> d.getStatus() == DocumentStatus.PENDIENTE).count();
            long processed = docs.stream().filter(d -> d.getStatus() == DocumentStatus.PROCESADO).count();
            long errors = docs.stream().filter(d -> d.getStatus() == DocumentStatus.ERROR).count();
            int chunks = docs.stream().filter(Document::isActive).mapToInt(Document::getChunkCount).sum();

            List<String> activeTitles = docs.stream()
                    .filter(Document::isActive)
                    .map(Document::getTitle)
                    .sorted(String::compareToIgnoreCase)
                    .toList();

            Map<String, Object> data = new LinkedHashMap<>();
            data.put("pending", pending);
            data.put("processed", processed);
            data.put("errors", errors);
            data.put("activeChunks", chunks);
            data.put("activeDocuments", activeTitles);
            data.put("checkedAt", Instant.now().toString());

            String summaryTitles = activeTitles.isEmpty()
                    ? "Ningún manual PDF indexado todavía."
                    : "Manuales vigentes (" + activeTitles.size() + "): "
                    + activeTitles.stream().limit(8).collect(java.util.stream.Collectors.joining("; "))
                    + (activeTitles.size() > 8 ? " (y " + (activeTitles.size() - 8) + " más)." : ".");

            return Map.of(
                    "content", List.of(Map.of("type", "text", "text",
                            "Índice documental: " + processed + " procesados, " + pending + " pendientes, "
                                    + errors + " con error. " + summaryTitles)),
                    "structuredContent", data,
                    "isError", false
            );
        }

        if ("getServiceStatus".equals(name)) {
            if (args == null || args.size() != 1 || !(args.get("service") instanceof String service)
                    || !ALLOWED_SERVICES.contains(service)) {
                throw new UnauthorizedToolException("Servicio o esquema rechazado por el servidor MCP.");
            }

            AiHealthStatus aiHealth = aiProcessingPort.healthCheck();
            String status = switch (service) {
                case "backend" -> "UP";
                case "ai-engine" -> aiHealth.up() ? "UP" : "DOWN";
                case "document-index" -> aiHealth.up() ? "UP" : "DEGRADED";
                default -> "UNKNOWN";
            };

            Map<String, Object> data = new LinkedHashMap<>();
            data.put("service", service);
            data.put("status", status);
            if ("ai-engine".equals(service) || "document-index".equals(service)) {
                data.put("circuitState", aiHealth.circuitState());
                data.put("activeNode", aiHealth.activeNode());
            }
            data.put("checkedAt", Instant.now().toString());

            return Map.of(
                    "content", List.of(Map.of("type", "text", "text", "Servicio " + service + ": " + status)),
                    "structuredContent", data,
                    "isError", false
            );
        }

        if ("getAcademicCalendar".equals(name)) {
            if (args != null && !args.isEmpty()) {
                throw new UnauthorizedToolException("Parámetros adicionales rechazados por el servidor MCP.");
            }
            List<CalendarEvent> events = academicDataPort.getAcademicCalendar();
            String summary = events.stream()
                    .map(e -> e.date() + ": " + e.title())
                    .reduce((a, b) -> a + " | " + b)
                    .orElse("Sin eventos registrados.");
            return Map.of(
                    "content", List.of(Map.of("type", "text", "text", "Calendario académico 2026-II: " + summary)),
                    "structuredContent", Map.of("period", "2026-II", "events", events),
                    "isError", false
            );
        }

        if ("getStudentSchedule".equals(name)) {
            if (!authenticated) {
                throw new UnauthorizedToolException("getStudentSchedule requiere sesión institucional autenticada.");
            }
            if (args != null && !args.isEmpty()) {
                throw new UnauthorizedToolException("getStudentSchedule no acepta parámetros.");
            }
            List<ScheduleItem> tomorrowItems = academicDataPort.getScheduleForStudent(actor).stream()
                    .filter(ScheduleItem::tomorrow)
                    .toList();
            String summary = tomorrowItems.isEmpty()
                    ? "No tienes clases registradas para mañana."
                    : "Mañana tienes " + tomorrowItems.stream()
                    .map(i -> i.course() + " (" + i.timeRange() + ", " + i.room() + ")")
                    .reduce((a, b) -> a + " y " + b).orElse("") + ".";
            return Map.of(
                    "content", List.of(Map.of("type", "text", "text", summary)),
                    "structuredContent", Map.of("student", actor, "period", "2026-II", "tomorrowClasses", tomorrowItems),
                    "isError", false
            );
        }

        if ("getStudentTramites".equals(name)) {
            if (!authenticated) {
                throw new UnauthorizedToolException("getStudentTramites requiere sesión institucional autenticada.");
            }
            String code = null;
            if (args != null && !args.isEmpty()) {
                if (args.size() != 1 || !(args.get("code") instanceof String rawCode)
                        || !TRAMITE_CODE_PATTERN.matcher(rawCode).matches()) {
                    throw new UnauthorizedToolException("Parámetro 'code' inválido en getStudentTramites.");
                }
                code = rawCode;
            }
            List<TramiteItem> tramites = academicDataPort.getTramitesForStudent(actor, code);
            String summary = tramites.isEmpty()
                    ? "No se encontraron trámites asociados a tu cuenta."
                    : tramites.stream()
                    .map(t -> t.code() + " (" + t.name() + "): " + t.status() + " desde " + t.date())
                    .reduce((a, b) -> a + " | " + b).orElse("");
            return Map.of(
                    "content", List.of(Map.of("type", "text", "text", summary)),
                    "structuredContent", Map.of("student", actor, "tramites", tramites),
                    "isError", false
            );
        }

        throw new UnauthorizedToolException("Herramienta rechazada en segunda capa por el servidor MCP: " + name);
    }
}
