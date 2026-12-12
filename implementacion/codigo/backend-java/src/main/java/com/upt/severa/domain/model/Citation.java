package com.upt.severa.domain.model;

/**
 * Referencia trazable a un fragmento recuperado de un PDF técnico.
 */
public record Citation(
        String chunkId,
        String documentId,
        int version,
        String title,
        int page,
        String snippet,
        double score
) {
}
