package com.upt.severa;

import com.upt.severa.application.port.out.DocumentRepositoryPort;
import com.upt.severa.domain.model.Document;
import com.upt.severa.domain.model.DocumentStatus;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Prueba RNF-04: caída de ProjectSevera informada en <= 10 s sin fingir respuesta.
 */
@SpringBootTest
@AutoConfigureMockMvc
class SeveraOutageTest {

    @TempDir
    static Path tempDir;

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry registry) {
        registry.add("app.storage.dir", () -> tempDir.toString());
        // Puerto cerrado localmente para simular caída inmediata de ProjectSevera
        registry.add("app.ai.base-url", () -> "http://127.0.0.1:19999");
        registry.add("app.ai.connect-timeout-ms", () -> "1500");
        registry.add("app.ai.health-timeout-ms", () -> "2000");
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private DocumentRepositoryPort repositoryPort;

    @Test
    void rnf04_reportsOutageInUnderTenSecondsFiveTimes() throws Exception {
        Document doc = new Document(
                "doc-outage-1", "m.pdf", "Manual", "doc-outage-1/v1.pdf",
                "123456", 50, 1, DocumentStatus.PROCESADO, 1, Instant.now(), Instant.now(), null, null
        );
        repositoryPort.saveNew(doc, "%PDF-1.4".getBytes(StandardCharsets.US_ASCII));

        for (int i = 0; i < 5; i++) {
            long start = System.currentTimeMillis();
            mockMvc.perform(post("/api/chat/query")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"question\":\"Como configurar IIS?\"}"))
                    .andExpect(status().isServiceUnavailable())
                    .andExpect(jsonPath("$.code").value("AI_ENGINE_UNAVAILABLE"));
            long elapsed = System.currentTimeMillis() - start;
            assertTrue(elapsed <= 10_000, "La detección tardó más de 10 s: " + elapsed + " ms");
        }
    }
}
