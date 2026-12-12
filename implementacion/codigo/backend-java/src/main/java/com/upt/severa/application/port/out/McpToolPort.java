package com.upt.severa.application.port.out;

import com.upt.severa.domain.model.McpToolResult;

import java.util.List;
import java.util.Map;

/**
 * Puerto de salida hacia el cliente/servidor MCP local de solo lectura.
 */
public interface McpToolPort {
    List<Map<String, Object>> listTools();

    McpToolResult callTool(String toolName, Map<String, Object> arguments, String actor, boolean authenticated);
}
