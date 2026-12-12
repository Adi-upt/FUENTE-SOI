package com.upt.severa.infrastructure.adapter.out.mcp;

import com.upt.severa.application.port.out.McpToolPort;
import com.upt.severa.domain.model.McpToolResult;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Adaptador cliente MCP que negocia initialize y ejecuta tools/list y tools/call vía JSON-RPC 2.0.
 */
@Component
public class McpClientAdapter implements McpToolPort {

    private final LocalMcpServer localMcpServer;
    private final AtomicLong rpcId = new AtomicLong(1);
    private volatile boolean initialized = false;

    public McpClientAdapter(LocalMcpServer localMcpServer) {
        this.localMcpServer = localMcpServer;
    }

    private void ensureInitialized() {
        if (!initialized) {
            localMcpServer.handleJsonRpc(Map.of(
                    "jsonrpc", "2.0",
                    "id", rpcId.getAndIncrement(),
                    "method", "initialize",
                    "params", Map.of("protocolVersion", "2025-06-18")
            ));
            initialized = true;
        }
    }

    @Override
    @SuppressWarnings("unchecked")
    public List<Map<String, Object>> listTools() {
        ensureInitialized();
        Map<String, Object> response = localMcpServer.handleJsonRpc(Map.of(
                "jsonrpc", "2.0",
                "id", rpcId.getAndIncrement(),
                "method", "tools/list",
                "params", Map.of()
        ));
        Map<String, Object> result = (Map<String, Object>) response.get("result");
        return (List<Map<String, Object>>) result.getOrDefault("tools", List.of());
    }

    @Override
    @SuppressWarnings("unchecked")
    public McpToolResult callTool(String toolName, Map<String, Object> arguments, String actor, boolean authenticated) {
        ensureInitialized();
        Map<String, Object> response = localMcpServer.handleJsonRpc(Map.of(
                "jsonrpc", "2.0",
                "id", rpcId.getAndIncrement(),
                "method", "tools/call",
                "authContext", Map.of(
                        "actor", actor == null ? "public-user" : actor,
                        "authenticated", authenticated
                ),
                "params", Map.of(
                        "name", toolName,
                        "arguments", arguments == null ? Map.of() : arguments
                )
        ));
        Map<String, Object> result = (Map<String, Object>) response.get("result");
        List<Map<String, Object>> content = (List<Map<String, Object>>) result.getOrDefault("content", List.of());
        String summary = content.isEmpty() ? "" : String.valueOf(content.get(0).get("text"));
        Map<String, Object> structured = (Map<String, Object>) result.getOrDefault("structuredContent", Map.of());
        boolean isError = Boolean.TRUE.equals(result.get("isError"));
        return new McpToolResult(toolName, isError, summary, structured);
    }
}
