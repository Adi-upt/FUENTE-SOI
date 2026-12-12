package com.upt.severa.application.service;

import com.upt.severa.application.port.in.QueryMcpToolUseCase;
import com.upt.severa.application.port.out.AuditLogPort;
import com.upt.severa.application.port.out.McpToolPort;
import com.upt.severa.domain.exception.UnauthorizedToolException;
import com.upt.severa.domain.model.McpToolResult;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Primera capa de validación y autorización para invocaciones MCP de solo lectura (RNF-02).
 */
public class QueryMcpToolService implements QueryMcpToolUseCase {

    public static final Set<String> PUBLIC_TOOLS = Set.of(
            "getDocumentIndexStatus",
            "getServiceStatus",
            "getAcademicCalendar"
    );
    public static final Set<String> STUDENT_AUTH_TOOLS = Set.of(
            "getStudentSchedule",
            "getStudentTramites"
    );
    public static final Set<String> ALLOWED_SERVICES = Set.of("backend", "ai-engine", "document-index");
    private static final Pattern TRAMITE_CODE_PATTERN = Pattern.compile("^[A-Z0-9-]{3,20}$");

    private final McpToolPort mcpToolPort;
    private final AuditLogPort auditLogPort;

    public QueryMcpToolService(McpToolPort mcpToolPort, AuditLogPort auditLogPort) {
        this.mcpToolPort = mcpToolPort;
        this.auditLogPort = auditLogPort;
    }

    @Override
    public List<Map<String, Object>> listAuthorizedTools() {
        return mcpToolPort.listTools();
    }

    @Override
    public McpToolResult invokeTool(String toolName, Map<String, Object> arguments, String actor, boolean authenticated) {
        String safeActor = (actor == null || actor.isBlank()) ? "public-user" : actor;
        boolean isAllowedTool = toolName != null && (PUBLIC_TOOLS.contains(toolName) || STUDENT_AUTH_TOOLS.contains(toolName));
        if (!isAllowedTool) {
            auditLogPort.record("MCP_TOOL_CALL", safeActor, "DENIED", "Herramienta no autorizada: " + toolName);
            throw new UnauthorizedToolException("Herramienta MCP no autorizada: " + toolName);
        }

        if (STUDENT_AUTH_TOOLS.contains(toolName) && !authenticated) {
            auditLogPort.record("MCP_TOOL_CALL", safeActor, "DENIED", "Acceso anónimo a herramienta personal: " + toolName);
            throw new UnauthorizedToolException("Debes iniciar sesión con tu cuenta institucional para usar " + toolName);
        }

        Map<String, Object> args = arguments == null ? Map.of() : arguments;
        validateArguments(toolName, args, safeActor);

        McpToolResult result = mcpToolPort.callTool(toolName, args, safeActor, authenticated);
        auditLogPort.record("MCP_TOOL_CALL", safeActor, result.error() ? "ERROR" : "SUCCESS", "tool=" + toolName);
        return result;
    }

    private void validateArguments(String toolName, Map<String, Object> args, String actor) {
        if ("getDocumentIndexStatus".equals(toolName) || "getAcademicCalendar".equals(toolName) || "getStudentSchedule".equals(toolName)) {
            if (!args.isEmpty()) {
                auditLogPort.record("MCP_TOOL_CALL", actor, "DENIED", "Parámetros adicionales no permitidos en " + toolName);
                throw new UnauthorizedToolException(toolName + " no acepta parámetros adicionales.");
            }
            return;
        }

        if ("getServiceStatus".equals(toolName)) {
            if (args.size() != 1 || !args.containsKey("service") || !(args.get("service") instanceof String service)) {
                auditLogPort.record("MCP_TOOL_CALL", actor, "DENIED", "Esquema inválido en getServiceStatus");
                throw new UnauthorizedToolException("getServiceStatus requiere exactamente el parámetro string 'service'.");
            }
            if (!ALLOWED_SERVICES.contains(service)) {
                auditLogPort.record("MCP_TOOL_CALL", actor, "DENIED", "Servicio fuera de allowlist: " + service);
                throw new UnauthorizedToolException("Servicio no permitido en allowlist: " + service);
            }
            return;
        }

        if ("getStudentTramites".equals(toolName)) {
            if (args.isEmpty()) {
                return;
            }
            if (args.size() != 1 || !args.containsKey("code") || !(args.get("code") instanceof String code)
                    || !TRAMITE_CODE_PATTERN.matcher(code).matches()) {
                auditLogPort.record("MCP_TOOL_CALL", actor, "DENIED", "Esquema o código inválido en getStudentTramites");
                throw new UnauthorizedToolException("getStudentTramites solo acepta opcionalmente un parámetro 'code' alfanumérico válido.");
            }
        }
    }
}
