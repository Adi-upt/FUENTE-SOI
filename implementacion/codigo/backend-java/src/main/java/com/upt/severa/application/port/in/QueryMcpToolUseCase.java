package com.upt.severa.application.port.in;

import com.upt.severa.domain.model.McpToolResult;

import java.util.List;
import java.util.Map;

/**
 * Puerto de entrada para listar e invocar herramientas MCP autorizadas de solo lectura.
 */
public interface QueryMcpToolUseCase {
    List<Map<String, Object>> listAuthorizedTools();

    McpToolResult invokeTool(String toolName, Map<String, Object> arguments, String actor, boolean authenticated);

    default McpToolResult invokeTool(String toolName, Map<String, Object> arguments, String actor) {
        boolean auth = actor != null && !actor.isBlank()
                && !"anonymous".equalsIgnoreCase(actor)
                && !"public-user".equalsIgnoreCase(actor);
        return invokeTool(toolName, arguments, actor, auth);
    }
}
