package com.upt.severa.domain.model;

/**
 * Contexto de una consulta de usuario en lenguaje natural.
 */
public record ConversationContext(
        String sessionId,
        String question,
        int topK,
        String actor
) {
}
