package com.upt.severa.domain.model;

/**
 * Elemento de horario académico de solo lectura para un estudiante autenticado.
 */
public record ScheduleItem(
        String day,
        String timeRange,
        String course,
        String room,
        boolean tomorrow
) {
}
