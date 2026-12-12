package com.upt.severa.domain.model;

/**
 * Solicitud de atención humana creada tras confirmación explícita del usuario.
 */
public record SupportTicket(
        String ticketId,
        String subject,
        String category,
        String summary,
        String actor,
        String createdAt,
        String status
) {
}
