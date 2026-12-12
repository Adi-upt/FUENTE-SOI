package com.upt.severa.infrastructure.config;

import com.upt.severa.application.port.in.AskQuestionUseCase;
import com.upt.severa.application.port.in.ManageDocumentUseCase;
import com.upt.severa.application.port.in.QueryMcpToolUseCase;
import com.upt.severa.application.port.out.AiProcessingPort;
import com.upt.severa.application.port.out.AuditLogPort;
import com.upt.severa.application.port.out.DocumentRepositoryPort;
import com.upt.severa.application.port.out.McpToolPort;
import com.upt.severa.application.service.AskQuestionService;
import com.upt.severa.application.service.ManageDocumentService;
import com.upt.severa.application.service.QueryMcpToolService;
import com.upt.severa.infrastructure.adapter.out.ai.AiCircuitBreaker;
import com.upt.severa.infrastructure.adapter.out.ai.PythonAiAdapter;
import com.upt.severa.infrastructure.adapter.out.ai.ResilientAiAdapter;
import com.upt.severa.infrastructure.adapter.out.ai.strategy.AiProviderStrategy;
import com.upt.severa.infrastructure.adapter.out.ai.strategy.FallbackApiStrategy;
import com.upt.severa.infrastructure.adapter.out.ai.strategy.ProjectSeveraStrategy;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;

/**
 * Cableado hexagonal de casos de uso y puertos de salida, con Circuit Breaker (State + Strategy).
 */
@Configuration
public class BeanConfig {

    @Bean
    @Primary
    public AiProcessingPort aiProcessingPort(
            AuditLogPort auditLogPort,
            @Value("${app.ai.base-url:http://127.0.0.1:8000}") String primaryUrl,
            @Value("${app.ai.api-key:}") String primaryKey,
            @Value("${app.ai.connect-timeout-ms:3000}") int connectTimeoutMs,
            @Value("${app.ai.health-timeout-ms:5000}") int healthTimeoutMs,
            @Value("${app.ai.query-timeout-ms:55000}") int queryTimeoutMs,
            @Value("${app.ai.fallback.enabled:false}") boolean fallbackEnabled,
            @Value("${app.ai.fallback.base-url:http://127.0.0.1:9001}") String fallbackUrl,
            @Value("${app.ai.fallback.api-key:}") String fallbackKey,
            @Value("${app.ai.circuit.failure-threshold:2}") int failureThreshold,
            @Value("${app.ai.circuit.open-duration-ms:30000}") long openDurationMs
    ) {
        AiProviderStrategy primaryStrategy = new ProjectSeveraStrategy(
                new PythonAiAdapter(primaryUrl, primaryKey, connectTimeoutMs, healthTimeoutMs, queryTimeoutMs));
        AiProviderStrategy fallbackStrategy = new FallbackApiStrategy(
                new PythonAiAdapter(fallbackUrl, fallbackKey, connectTimeoutMs, healthTimeoutMs, queryTimeoutMs));
        AiCircuitBreaker cb = new AiCircuitBreaker(failureThreshold, openDurationMs);
        return new ResilientAiAdapter(primaryStrategy, fallbackStrategy, fallbackEnabled, cb, auditLogPort);
    }

    @Bean
    public QueryMcpToolUseCase queryMcpToolUseCase(McpToolPort mcpToolPort, AuditLogPort auditLogPort) {
        return new QueryMcpToolService(mcpToolPort, auditLogPort);
    }

    @Bean
    public ManageDocumentUseCase manageDocumentUseCase(
            DocumentRepositoryPort repositoryPort,
            AiProcessingPort aiProcessingPort,
            AuditLogPort auditLogPort,
            @Value("${app.documents.max-size-bytes:36700160}") long maxSizeBytes
    ) {
        return new ManageDocumentService(repositoryPort, aiProcessingPort, auditLogPort, maxSizeBytes);
    }

    @Bean
    public AskQuestionUseCase askQuestionUseCase(
            AiProcessingPort aiProcessingPort,
            DocumentRepositoryPort repositoryPort,
            QueryMcpToolUseCase mcpToolUseCase,
            AuditLogPort auditLogPort
    ) {
        return new AskQuestionService(aiProcessingPort, repositoryPort, mcpToolUseCase, auditLogPort);
    }
}
