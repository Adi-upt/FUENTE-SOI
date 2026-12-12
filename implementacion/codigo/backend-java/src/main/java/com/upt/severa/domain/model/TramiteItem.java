package com.upt.severa.domain.model;

/**
 * Trámite académico registrado de un estudiante (solo lectura vía MCP).
 */
public record TramiteItem(
        String code,
        String name,
        String status,
        String date,
        String detail
) {
}
