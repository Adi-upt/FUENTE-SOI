package com.upt.severa.infrastructure.adapter.in.web;

import com.upt.severa.application.port.in.ManageDocumentUseCase;
import com.upt.severa.application.port.out.AcademicDataPort;
import com.upt.severa.domain.model.Document;
import com.upt.severa.domain.model.DocumentStatus;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

import java.util.List;

/**
 * Controlador de vistas Thymeleaf para el Portal Público, Login, Portal Académico, Asistente y Panel Admin.
 */
@Controller
public class WebViewController {

    private final ManageDocumentUseCase manageDocumentUseCase;
    private final AcademicDataPort academicDataPort;

    public WebViewController(ManageDocumentUseCase manageDocumentUseCase, AcademicDataPort academicDataPort) {
        this.manageDocumentUseCase = manageDocumentUseCase;
        this.academicDataPort = academicDataPort;
    }

    @GetMapping("/")
    public String index(Model model, Authentication authentication) {
        List<Document> activeDocs = manageDocumentUseCase.listAll().stream()
                .filter(d -> d.getStatus() == DocumentStatus.PROCESADO)
                .toList();
        model.addAttribute("activeDocuments", activeDocs);
        model.addAttribute("folders", extractFolders(activeDocs));
        model.addAttribute("calendarEvents", academicDataPort.getAcademicCalendar());
        model.addAttribute("isAuthenticated", isAuthenticated(authentication));
        return "index";
    }

    @GetMapping("/login")
    public String login() {
        return "login";
    }

    @GetMapping("/portal")
    public String portal(Model model, Authentication authentication) {
        String user = authentication.getName();
        boolean isAdmin = authentication.getAuthorities().stream()
                .anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
        model.addAttribute("studentName", isAdmin ? "Administrador UPT" : "Estudiante UPT");
        model.addAttribute("username", user);
        model.addAttribute("isAdmin", isAdmin);
        model.addAttribute("schedule", academicDataPort.getScheduleForStudent(user));
        model.addAttribute("tomorrowSchedule", academicDataPort.getScheduleForStudent(user).stream()
                .filter(s -> s.tomorrow()).toList());
        model.addAttribute("tramites", academicDataPort.getTramitesForStudent(user, null));
        model.addAttribute("calendarEvents", academicDataPort.getAcademicCalendar());
        model.addAttribute("tickets", academicDataPort.listTicketsForStudent(user));
        model.addAttribute("folders", extractActiveFolders());
        return "portal";
    }

    @GetMapping("/asistente")
    public String asistente(Model model, Authentication authentication) {
        boolean auth = isAuthenticated(authentication);
        boolean isAdmin = auth && authentication.getAuthorities().stream()
                .anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
        model.addAttribute("isAuthenticated", auth);
        model.addAttribute("isAdmin", isAdmin);
        model.addAttribute("username", auth ? authentication.getName() : "Invitado");
        model.addAttribute("folders", extractActiveFolders());
        return "asistente";
    }

    @GetMapping("/admin")
    public String admin(Model model) {
        List<Document> allDocs = manageDocumentUseCase.listAll();
        model.addAttribute("documents", allDocs);
        model.addAttribute("folders", extractFolders(allDocs));
        return "admin";
    }

    private List<String> extractActiveFolders() {
        List<Document> activeDocs = manageDocumentUseCase.listAll().stream()
                .filter(d -> d.getStatus() == DocumentStatus.PROCESADO)
                .toList();
        return extractFolders(activeDocs);
    }

    private static List<String> extractFolders(List<Document> docs) {
        List<String> list = docs.stream()
                .map(Document::getFolder)
                .distinct()
                .sorted(String.CASE_INSENSITIVE_ORDER)
                .toList();
        return list.isEmpty() ? List.of(Document.DEFAULT_FOLDER) : list;
    }

    private static boolean isAuthenticated(Authentication authentication) {
        return authentication != null
                && authentication.isAuthenticated()
                && !(authentication instanceof AnonymousAuthenticationToken);
    }
}
