package com.upt.severa.infrastructure.adapter.out.persistence;

import com.upt.severa.application.port.out.AcademicDataPort;
import com.upt.severa.domain.model.CalendarEvent;
import com.upt.severa.domain.model.ScheduleItem;
import com.upt.severa.domain.model.SupportTicket;
import com.upt.severa.domain.model.TramiteItem;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Adaptador de datos académicos de solo lectura y registro confirmado de solicitudes de atención (UPT 2026-II).
 */
@Component
public class InMemoryAcademicDataAdapter implements AcademicDataPort {

    private final List<ScheduleItem> defaultSchedule = List.of(
            new ScheduleItem("Lun", "08:00–10:00", "Ingeniería de Software II", "Lab-301", false),
            new ScheduleItem("Mar", "10:00–12:00", "Redes y Comunicaciones", "Aula-204", false),
            new ScheduleItem("Mié", "08:00–10:00", "Sistemas Operativos I", "Lab-402", true),
            new ScheduleItem("Mié", "10:00–12:00", "Arquitectura de Computadoras", "Aula-105", true),
            new ScheduleItem("Jue", "08:00–10:00", "Sistemas Operativos I (Práctica)", "Lab-402", false),
            new ScheduleItem("Vie", "14:00–16:00", "Gestión de Proyectos TI", "Aula-302", false)
    );

    private final List<TramiteItem> defaultTramites = List.of(
            new TramiteItem("TRM-2026-014", "Constancia de estudios", "En revisión", "04/12/2026", "Validación por Secretaría Académica."),
            new TramiteItem("TRM-2026-009", "Solicitud de beca socioeconómica", "Aprobado", "28/11/2026", "Beneficio aplicado al ciclo 2026-II.")
    );

    private final List<CalendarEvent> calendarEvents = List.of(
            new CalendarEvent("2026-12-11", 10, "Hoy — Semana de evaluaciones de Unidad III", "Académico"),
            new CalendarEvent("2026-12-16", 16, "Exposición de Proyectos Integradores", "Evento"),
            new CalendarEvent("2026-12-20", 20, "Fecha límite de retiro de cursos (2026-II)", "Fecha límite"),
            new CalendarEvent("2026-12-27", 27, "Cierre oficial de actas y notas", "Evento")
    );

    private final List<SupportTicket> tickets = new CopyOnWriteArrayList<>();

    @Override
    public List<ScheduleItem> getScheduleForStudent(String username) {
        if (username == null || username.isBlank()) {
            return List.of();
        }
        return defaultSchedule;
    }

    @Override
    public List<TramiteItem> getTramitesForStudent(String username, String codeFilter) {
        if (username == null || username.isBlank()) {
            return List.of();
        }
        if (codeFilter == null || codeFilter.isBlank()) {
            return defaultTramites;
        }
        String target = codeFilter.trim().toUpperCase(Locale.ROOT);
        return defaultTramites.stream()
                .filter(t -> t.code().equalsIgnoreCase(target))
                .toList();
    }

    @Override
    public List<CalendarEvent> getAcademicCalendar() {
        return calendarEvents;
    }

    @Override
    public List<SupportTicket> listTicketsForStudent(String username) {
        if (username == null || username.isBlank()) {
            return List.of();
        }
        List<SupportTicket> result = new ArrayList<>();
        for (SupportTicket t : tickets) {
            if (username.equalsIgnoreCase(t.actor())) {
                result.add(t);
            }
        }
        return result;
    }

    @Override
    public SupportTicket createSupportTicket(String username, String subject, String category, String summary) {
        String id = "SOL-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase(Locale.ROOT);
        SupportTicket ticket = new SupportTicket(
                id,
                subject == null || subject.isBlank() ? "Consulta académica general" : subject.trim(),
                category == null || category.isBlank() ? "Trámites" : category.trim(),
                summary == null || summary.isBlank() ? "Derivación solicitada desde el asistente." : summary.trim(),
                username,
                Instant.now().toString(),
                "Registrado"
        );
        tickets.add(0, ticket);
        return ticket;
    }
}
