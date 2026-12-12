package com.upt.severa.infrastructure.adapter.in.web;

import com.upt.severa.application.port.in.QueryMcpToolUseCase;
import com.upt.severa.domain.model.McpToolResult;
import jakarta.validation.constraints.NotBlank;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * Controlador REST para exposición controlada del catálogo e invocación MCP de solo lectura (CU-03).
 */
@RestController
@RequestMapping("/api/mcp")
public class McpController {

    private final QueryMcpToolUseCase queryMcpToolUseCase;

    public McpController(QueryMcpToolUseCase queryMcpToolUseCase) {
        this.queryMcpToolUseCase = queryMcpToolUseCase;
    }

    public record McpCallRequest(
            @NotBlank String toolName,
            Map<String, Object> arguments
    ) {
    }

    @GetMapping("/tools")
    public List<Map<String, Object>> listTools() {
        return queryMcpToolUseCase.listAuthorizedTools();
    }

    @PostMapping("/call")
    public McpToolResult callTool(@RequestBody McpCallRequest request, Authentication authentication) {
        boolean authenticated = authentication != null
                && authentication.isAuthenticated()
                && !(authentication instanceof AnonymousAuthenticationToken);
        String actor = authenticated ? authentication.getName() : "public-user";
        return queryMcpToolUseCase.invokeTool(request.toolName(), request.arguments(), actor, authenticated);
    }
}
