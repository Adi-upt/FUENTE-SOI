package com.upt.severa.infrastructure.adapter.out.ai;

import com.upt.severa.application.port.out.AiProcessingPort;
import com.upt.severa.domain.exception.AiEngineUnavailableException;
import com.upt.severa.domain.exception.InvalidDocumentException;
import com.upt.severa.domain.model.AiHealthStatus;
import com.upt.severa.domain.model.Citation;
import com.upt.severa.domain.model.Document;
import com.upt.severa.domain.model.McpToolResult;
import com.upt.severa.domain.model.QueryResult;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Adaptador HTTP hacia una instancia FastAPI del motor RAG (ProjectSevera o respaldo).
 */
public class PythonAiAdapter implements AiProcessingPort {

    private final RestClient healthClient;
    private final RestClient queryClient;
    private final String apiKey;

    public PythonAiAdapter(
            @Value("${app.ai.base-url:http://127.0.0.1:8000}") String baseUrl,
            @Value("${app.ai.api-key:}") String apiKey,
            @Value("${app.ai.connect-timeout-ms:3000}") int connectTimeoutMs,
            @Value("${app.ai.health-timeout-ms:5000}") int healthTimeoutMs,
            @Value("${app.ai.query-timeout-ms:55000}") int queryTimeoutMs
    ) {
        this.apiKey = apiKey == null ? "" : apiKey.trim();
        this.healthClient = buildClient(baseUrl, connectTimeoutMs, healthTimeoutMs);
        this.queryClient = buildClient(baseUrl, connectTimeoutMs, queryTimeoutMs);
    }

    private RestClient buildClient(String baseUrl, int connectMs, int readMs) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofMillis(connectMs));
        factory.setReadTimeout(Duration.ofMillis(readMs));
        return RestClient.builder()
                .baseUrl(baseUrl)
                .requestFactory(factory)
                .build();
    }

    @Override
    @SuppressWarnings("unchecked")
    public AiHealthStatus healthCheck() {
        try {
            Map<String, Object> body = healthClient.get()
                    .uri("/health")
                    .retrieve()
                    .body(Map.class);
            if (body == null) {
                return new AiHealthStatus(false, "project-severa-rag", "unknown", false, 0, 0, "unknown");
            }
            return new AiHealthStatus(
                    "UP".equalsIgnoreCase(String.valueOf(body.get("status"))),
                    String.valueOf(body.getOrDefault("service", "project-severa-rag")),
                    String.valueOf(body.getOrDefault("llmProvider", "unknown")),
                    Boolean.TRUE.equals(body.get("llmReachable")),
                    toInt(body.get("documentCount")),
                    toInt(body.get("chunkCount")),
                    String.valueOf(body.getOrDefault("indexGeneration", "gen-0"))
            );
        } catch (Exception ex) {
            return new AiHealthStatus(false, "project-severa-rag", "unavailable", false, 0, 0, "unavailable");
        }
    }

    @Override
    @SuppressWarnings("unchecked")
    public int indexDocument(Document document, byte[] pdfBytes) {
        try {
            MultiValueMap<String, Object> form = new LinkedMultiValueMap<>();
            form.add("file", new ByteArrayResource(pdfBytes) {
                @Override
                public String getFilename() {
                    return document.getOriginalName();
                }
            });
            form.add("documentId", document.getDocumentId());
            form.add("version", String.valueOf(document.getVersion()));
            form.add("title", document.getTitle());
            form.add("sha256", document.getSha256());

            RestClient.RequestBodySpec spec = queryClient.post()
                    .uri("/api/v1/documents/index")
                    .contentType(MediaType.MULTIPART_FORM_DATA);
            if (!apiKey.isEmpty()) {
                spec = spec.header("X-API-Key", apiKey);
            }

            Map<String, Object> resp = spec.body(form).retrieve().body(Map.class);
            if (resp == null) {
                throw new AiEngineUnavailableException("Respuesta vacía al indexar documento en ProjectSevera.");
            }
            return toInt(resp.get("chunkCount"));
        } catch (InvalidDocumentException | AiEngineUnavailableException ex) {
            throw ex;
        } catch (HttpClientErrorException ex) {
            if (ex.getStatusCode().value() == 400) {
                throw new InvalidDocumentException(
                        "El PDF no pudo procesarse (sin texto extraíble o estructura inválida): " + ex.getResponseBodyAsString());
            }
            throw new AiEngineUnavailableException("Error HTTP del motor ProjectSevera al indexar el PDF: " + ex.getMessage(), ex);
        } catch (Exception ex) {
            throw new AiEngineUnavailableException("No se pudo indexar el PDF en ProjectSevera: " + ex.getMessage(), ex);
        }
    }

    @Override
    public void deleteDocument(String documentId, int version) {
        try {
            RestClient.RequestHeadersSpec<?> spec = healthClient.delete()
                    .uri("/api/v1/documents/{id}?version={v}", documentId, version);
            if (!apiKey.isEmpty()) {
                spec = spec.header("X-API-Key", apiKey);
            }
            spec.retrieve().toBodilessEntity();
        } catch (Exception ex) {
            throw new AiEngineUnavailableException("Error retirando documento del índice ProjectSevera: " + ex.getMessage(), ex);
        }
    }

    @Override
    @SuppressWarnings("unchecked")
    public QueryResult query(String question, List<Document> activeDocuments, int topK, McpToolResult mcpContext) {
        // Fail-fast check <= 5 s para cumplir RNF-04 cuando Severa o Tailscale están caídos
        AiHealthStatus health = healthCheck();
        if (!health.up()) {
            throw new AiEngineUnavailableException("ProjectSevera no está disponible en este momento (verificado fail-fast).");
        }

        try {
            List<Map<String, Object>> refs = activeDocuments.stream()
                    .map(d -> Map.<String, Object>of("documentId", d.getDocumentId(), "version", d.getVersion()))
                    .toList();

            Map<String, Object> payload = new HashMap<>();
            payload.put("question", question);
            payload.put("activeDocuments", refs);
            payload.put("topK", topK);
            if (mcpContext != null) {
                payload.put("mcpContext", Map.of(
                        "toolName", mcpContext.toolName(),
                        "summary", mcpContext.summary(),
                        "data", mcpContext.structuredContent()
                ));
            }

            RestClient.RequestBodySpec spec = queryClient.post()
                    .uri("/api/v1/query")
                    .contentType(MediaType.APPLICATION_JSON);
            if (!apiKey.isEmpty()) {
                spec = spec.header("X-API-Key", apiKey);
            }

            Map<String, Object> body = spec.body(payload).retrieve().body(Map.class);
            if (body == null) {
                throw new AiEngineUnavailableException("Respuesta nula de ProjectSevera.");
            }

            List<Map<String, Object>> rawCitations = (List<Map<String, Object>>) body.getOrDefault("citations", List.of());
            List<Citation> citations = rawCitations.stream()
                    .map(c -> new Citation(
                            String.valueOf(c.get("chunkId")),
                            String.valueOf(c.get("documentId")),
                            toInt(c.get("version")),
                            String.valueOf(c.get("title")),
                            toInt(c.get("page")),
                            String.valueOf(c.get("snippet")),
                            toDouble(c.get("score"))
                    ))
                    .toList();

            return new QueryResult(
                    String.valueOf(body.get("answer")),
                    Boolean.TRUE.equals(body.get("insufficientEvidence")),
                    citations,
                    mcpContext,
                    String.valueOf(body.getOrDefault("modelUsed", "unknown")),
                    toLong(body.get("retrievalMs")),
                    toLong(body.get("generationMs")),
                    String.valueOf(body.getOrDefault("indexGeneration", "gen-0"))
            );
        } catch (AiEngineUnavailableException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new AiEngineUnavailableException("Fallo de comunicación con ProjectSevera: " + ex.getMessage(), ex);
        }
    }

    private static int toInt(Object val) {
        return val instanceof Number n ? n.intValue() : 0;
    }

    private static long toLong(Object val) {
        return val instanceof Number n ? n.longValue() : 0L;
    }

    private static double toDouble(Object val) {
        return val instanceof Number n ? n.doubleValue() : 0.0;
    }
}
