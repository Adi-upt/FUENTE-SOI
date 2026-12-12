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
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Cableado hexagonal de casos de uso y puertos de salida.
 */
@Configuration
public class BeanConfig {

    @Bean
    public QueryMcpToolUseCase queryMcpToolUseCase(McpToolPort mcpToolPort, AuditLogPort auditLogPort) {
        return new QueryMcpToolService(mcpToolPort, auditLogPort);
    }

    @Bean
    public ManageDocumentUseCase manageDocumentUseCase(
            DocumentRepositoryPort repositoryPort,
            AiProcessingPort aiProcessingPort,
            AuditLogPort auditLogPort,
            @Value("${app.documents.max-size-bytes:15728640}") long maxSizeBytes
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
