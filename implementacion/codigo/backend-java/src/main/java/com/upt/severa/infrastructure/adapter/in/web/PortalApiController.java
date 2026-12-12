package com.upt.severa.infrastructure.adapter.in.web;

import com.upt.severa.application.port.out.AcademicDataPort;
import com.upt.severa.application.port.out.AuditLogPort;
import com.upt.severa.domain.model.SupportTicket;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * Controlador REST para el portal académico del estudiante, tickets confirmados y feedback del asistente.
 */
@RestController
public class PortalApiController {

    private final AcademicDataPort academicDataPort;
    private final AuditLogPort auditLogPort;

    public PortalApiController(AcademicDataPort academicDataPort, AuditLogPort auditLogPort) {
        this.academicDataPort = academicDataPort;
        this.auditLogPort = auditLogPort;
    }

    public record TicketCreateRequest(
            @NotBlank(message = "El asunto es obligatorio") String subject,
            String category,
            @NotBlank(message = "El resumen es obligatorio") String summary
    ) {
    }

    public record FeedbackRequest(
            boolean helpful,
            String question
    ) {
    }

    @GetMapping("/api/portal/summary")
    public Map<String, Object> portalSummary(Authentication authentication) {
        String user = authentication.getName();
        return Map.of(
                "student", user,
                "period", "2026-II",
                "schedule", academicDataPort.getScheduleForStudent(user),
                "tramites", academicDataPort.getTramitesForStudent(user, null),
                "calendar", academicDataPort.getAcademicCalendar(),
                "tickets", academicDataPort.listTicketsForStudent(user)
        );
    }

    @PostMapping("/api/tickets")
    public ResponseEntity<SupportTicket> createTicket(
            @Valid @RequestBody TicketCreateRequest request,
            Authentication authentication
    ) {
        String actor = authentication.getName();
        SupportTicket ticket = academicDataPort.createSupportTicket(
                actor, request.subject(), request.category(), request.summary());
        auditLogPort.record("HUMAN_HANDOFF_TICKET", actor, "CREATED", "ticketId=" + ticket.ticketId());
        return ResponseEntity.status(HttpStatus.CREATED).body(ticket);
    }

    @PostMapping("/api/chat/feedback")
    public Map<String, Object> recordFeedback(@RequestBody FeedbackRequest request, Authentication authentication) {
        String actor = (authentication != null && authentication.isAuthenticated()) ? authentication.getName() : "public-user";
        auditLogPort.record("CHAT_FEEDBACK", actor, request.helpful() ? "HELPFUL" : "NOT_HELPFUL", "feedback_recorded");
        return Map.of("recorded", true, "helpful", request.helpful());
    }
}
