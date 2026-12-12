package com.upt.severa.application.port.out;

import com.upt.severa.domain.model.CalendarEvent;
import com.upt.severa.domain.model.ScheduleItem;
import com.upt.severa.domain.model.SupportTicket;
import com.upt.severa.domain.model.TramiteItem;

import java.util.List;

/**
 * Puerto de salida para consulta de datos académicos (solo lectura) y registro confirmado de derivación humana.
 */
public interface AcademicDataPort {
    List<ScheduleItem> getScheduleForStudent(String username);

    List<TramiteItem> getTramitesForStudent(String username, String codeFilter);

    List<CalendarEvent> getAcademicCalendar();

    List<SupportTicket> listTicketsForStudent(String username);

    SupportTicket createSupportTicket(String username, String subject, String category, String summary);
}
