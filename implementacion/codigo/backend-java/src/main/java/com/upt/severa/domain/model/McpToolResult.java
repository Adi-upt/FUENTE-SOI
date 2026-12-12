package com.upt.severa.domain.model;

import java.util.Map;

/**
 * Resultado estructurado de una invocación autorizada de herramienta MCP de solo lectura.
 */
public record McpToolResult(
        String toolName,
        boolean error,
        String summary,
        Map<String, Object> structuredContent
) {
}
