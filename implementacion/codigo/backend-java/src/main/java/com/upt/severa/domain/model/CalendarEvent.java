package com.upt.severa.domain.model;

/**
 * Evento oficial del calendario académico universitario.
 */
public record CalendarEvent(
        String date,
        int dayOfMonth,
        String title,
        String category
) {
}
