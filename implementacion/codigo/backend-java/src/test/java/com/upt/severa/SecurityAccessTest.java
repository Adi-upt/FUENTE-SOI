package com.upt.severa;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.file.Path;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class SecurityAccessTest {

    @TempDir
    static Path tempDir;

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry registry) {
        registry.add("app.storage.dir", () -> tempDir.toString());
    }

    @Autowired
    private MockMvc mockMvc;

    @Test
    void rnf01_rejectsTenUnauthorizedAdminRequests() throws Exception {
        mockMvc.perform(get("/api/admin/documents")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/admin/documents/doc-1/file")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/admin/documents/doc-2/file")).andExpect(status().isUnauthorized());
        mockMvc.perform(multipart("/api/admin/documents")
                .file(new MockMultipartFile("file", "a.pdf", "application/pdf", "%PDF-1.4".getBytes()))
                .with(csrf())).andExpect(status().isUnauthorized());
        mockMvc.perform(multipart("/api/admin/documents")
                .file(new MockMultipartFile("file", "b.pdf", "application/pdf", "%PDF-1.4".getBytes()))
                .with(csrf())).andExpect(status().isUnauthorized());
        mockMvc.perform(delete("/api/admin/documents/doc-1").with(csrf())).andExpect(status().isUnauthorized());
        mockMvc.perform(delete("/api/admin/documents/doc-2").with(csrf())).andExpect(status().isUnauthorized());
        mockMvc.perform(delete("/api/admin/documents/doc-3").with(csrf())).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/admin")).andExpect(status().is3xxRedirection());
        mockMvc.perform(get("/portal")).andExpect(status().is3xxRedirection());
    }

    @Test
    void publicFigmaPagesReturnOk() throws Exception {
        mockMvc.perform(get("/")).andExpect(status().isOk());
        mockMvc.perform(get("/login")).andExpect(status().isOk());
        mockMvc.perform(get("/asistente")).andExpect(status().isOk());
    }

    @Test
    @WithMockUser(username = "estudiante", roles = {"STUDENT"})
    void studentCanAccessPortalAndTicketsButNotAdminEndpoints() throws Exception {
        mockMvc.perform(get("/portal")).andExpect(status().isOk());
        mockMvc.perform(get("/api/portal/summary")).andExpect(status().isOk());
        mockMvc.perform(post("/api/tickets")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"subject\":\"Constancia\",\"category\":\"Trámites\",\"summary\":\"Solicitud confirmada\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("Registrado"));
        mockMvc.perform(get("/api/admin/documents")).andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(username = "admin", roles = {"ADMIN"})
    void adminRoleCanAccessProtectedDocumentListing() throws Exception {
        mockMvc.perform(get("/api/admin/documents")).andExpect(status().isOk());
        mockMvc.perform(get("/admin")).andExpect(status().isOk());
    }
}
