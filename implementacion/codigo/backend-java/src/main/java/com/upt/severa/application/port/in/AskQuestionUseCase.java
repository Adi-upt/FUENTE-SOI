package com.upt.severa.application.port.in;

import com.upt.severa.domain.model.AiHealthStatus;
import com.upt.severa.domain.model.ConversationContext;
import com.upt.severa.domain.model.QueryResult;

/**
 * Puerto de entrada para consultas en lenguaje natural sobre manuales PDF y estado operativo.
 */
public interface AskQuestionUseCase {
    QueryResult ask(ConversationContext context);

    AiHealthStatus checkAiHealth();
}
