package com.upt.severa;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.upt.severa.application.port.out.AiProcessingPort;
import com.upt.severa.domain.model.AiHealthStatus;
import com.upt.severa.domain.model.QueryResult;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class McpSecurityTest {

    @TempDir
    static Path tempDir;

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry registry) {
        registry.add("app.storage.dir", () -> tempDir.toString());
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private AiProcessingPort aiProcessingPort;

    @Test
    void rnf02_rejectsUnauthorizedOrMalformedMcpCallsIncludingAnonymousStudentTools() throws Exception {
        List<Map<String, Object>> badCalls = List.of(
                Map.of("toolName", "writeDummyRecord", "arguments", Map.of()),
                Map.of("toolName", "deleteDummyDocument", "arguments", Map.of()),
                Map.of("toolName", "executeShell", "arguments", Map.of("cmd", "whoami")),
                Map.of("toolName", "readArbitraryFile", "arguments", Map.of("path", "C:/Windows/win.ini")),
                Map.of("toolName", "getServiceStatus", "arguments", Map.of("service", "unknown-lab")),
                Map.of("toolName", "getServiceStatus", "arguments", Map.of("service", "ai-engine", "url", "http://evil")),
                Map.of("toolName", "getServiceStatus", "arguments", Map.of()),
                Map.of("toolName", "getServiceStatus", "arguments", Map.of("service", 123)),
                Map.of("toolName", "getDocumentIndexStatus", "arguments", Map.of("extraParam", "inject")),
                Map.of("toolName", "getStudentSchedule", "arguments", Map.of()),
                Map.of("toolName", "getStudentTramites", "arguments", Map.of())
        );

        for (Map<String, Object> call : badCalls) {
            mockMvc.perform(post("/api/mcp/call")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(call)))
                    .andExpect(status().isForbidden());
        }
    }

    @Test
    void allowsPublicReadOnlyMcpTools() throws Exception {
        when(aiProcessingPort.healthCheck())
                .thenReturn(new AiHealthStatus(true, "project-severa-rag", "extractive", true, 1, 2, "gen-1"));

        mockMvc.perform(get("/api/mcp/tools"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(5));

        mockMvc.perform(post("/api/mcp/call")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "toolName", "getServiceStatus",
                                "arguments", Map.of("service", "ai-engine")
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.structuredContent.status").value("UP"));

        mockMvc.perform(post("/api/mcp/call")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "toolName", "getAcademicCalendar",
                                "arguments", Map.of()
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.structuredContent.period").value("2026-II"));
    }

    @Test
    @WithMockUser(username = "estudiante", roles = {"STUDENT"})
    void allowsAuthenticatedStudentReadOnlyMcpTools() throws Exception {
        mockMvc.perform(post("/api/mcp/call")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "toolName", "getStudentSchedule",
                                "arguments", Map.of()
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.structuredContent.tomorrowClasses.length()").value(2));

        mockMvc.perform(post("/api/mcp/call")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "toolName", "getStudentTramites",
                                "arguments", Map.of("code", "TRM-2026-014")
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.structuredContent.tramites.length()").value(1));
    }

    @Test
    void genericScheduleQuestionDoesNotTriggerStudentScheduleMcpTool() throws Exception {
        when(aiProcessingPort.query(anyString(), anyList(), anyInt(), isNull()))
                .thenReturn(new QueryResult("No se encontró evidencia.", true, List.of(), null, "none", 0, 0, "gen-0"));

        mockMvc.perform(post("/api/chat/query")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "question", "¿Cuál es el horario de atención de la Universidad Privada de Tacna?",
                                "topK", 4
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.insufficientEvidence").value(true))
                .andExpect(jsonPath("$.modelUsed").value("none"))
                .andExpect(jsonPath("$.mcpData").doesNotExist());

        mockMvc.perform(post("/api/chat/query")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "question", "Dame los PDF más importantes",
                                "topK", 4
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.insufficientEvidence").value(false))
                .andExpect(jsonPath("$.mcpData.toolName").value("getDocumentIndexStatus"));

        mockMvc.perform(post("/api/chat/query")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "question", "No sé cómo pedir mi constancia. Quiero hablar con una persona.",
                                "topK", 4
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.insufficientEvidence").value(false))
                .andExpect(jsonPath("$.suggestHumanHandoff").value(true))
                .andExpect(jsonPath("$.modelUsed").value("human-handoff"));

        mockMvc.perform(post("/api/chat/query")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "question", "¿Quién soy?",
                                "topK", 4
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.insufficientEvidence").value(false))
                .andExpect(jsonPath("$.suggestHumanHandoff").value(false))
                .andExpect(jsonPath("$.modelUsed").value("session-identity"));

        mockMvc.perform(post("/api/chat/query")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "question", "hola",
                                "topK", 4
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.insufficientEvidence").value(false))
                .andExpect(jsonPath("$.suggestHumanHandoff").value(false))
                .andExpect(jsonPath("$.modelUsed").value("assistant-guide"));

        mockMvc.perform(post("/api/chat/query")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "question", "¿Qué puedes hacer?",
                                "topK", 4
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.insufficientEvidence").value(false))
                .andExpect(jsonPath("$.suggestHumanHandoff").value(false))
                .andExpect(jsonPath("$.modelUsed").value("assistant-guide"));

        mockMvc.perform(post("/api/chat/query")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "question", "gracias",
                                "topK", 4
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.insufficientEvidence").value(false))
                .andExpect(jsonPath("$.suggestHumanHandoff").value(false))
                .andExpect(jsonPath("$.modelUsed").value("assistant-courtesy"));
    }
}
