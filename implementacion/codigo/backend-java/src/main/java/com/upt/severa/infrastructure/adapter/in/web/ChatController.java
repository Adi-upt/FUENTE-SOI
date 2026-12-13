package com.upt.severa.infrastructure.adapter.in.web;

import com.upt.severa.application.port.in.AskQuestionUseCase;
import com.upt.severa.domain.model.AiHealthStatus;
import com.upt.severa.domain.model.ConversationContext;
import com.upt.severa.domain.model.QueryResult;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Controlador REST para consultas públicas en lenguaje natural (CU-01) y estado de ProjectSevera.
 */
@RestController
@RequestMapping("/api/chat")
public class ChatController {

    private final AskQuestionUseCase askQuestionUseCase;

    public ChatController(AskQuestionUseCase askQuestionUseCase) {
        this.askQuestionUseCase = askQuestionUseCase;
    }

    public record ChatRequest(
            @NotBlank(message = "La pregunta es obligatoria") String question,
            String sessionId,
            @Min(1) @Max(10) Integer topK,
            String folder
    ) {
    }

    @PostMapping("/query")
    public QueryResult query(@Valid @RequestBody ChatRequest request, Authentication authentication) {
        String actor = (authentication != null && authentication.isAuthenticated())
                ? authentication.getName()
                : "public-user";
        int topK = request.topK() == null ? 5 : request.topK();
        return askQuestionUseCase.ask(new ConversationContext(request.sessionId(), request.question(), topK, actor, request.folder()));
    }

    @GetMapping("/health")
    public AiHealthStatus health() {
        return askQuestionUseCase.checkAiHealth();
    }
}
