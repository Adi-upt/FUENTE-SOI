package com.upt.severa.domain.model;

/**
 * Paso verificable de la traza de razonamiento mostrado en la vista de demostración.
 */
public record TraceStep(
        int step,
        String tag,
        String title,
        String detail
) {
}
