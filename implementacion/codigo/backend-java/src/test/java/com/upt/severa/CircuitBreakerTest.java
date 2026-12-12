package com.upt.severa;

import com.upt.severa.application.port.out.AuditLogPort;
import com.upt.severa.domain.exception.AiEngineUnavailableException;
import com.upt.severa.domain.model.AiHealthStatus;
import com.upt.severa.domain.model.Document;
import com.upt.severa.domain.model.McpToolResult;
import com.upt.severa.domain.model.QueryResult;
import com.upt.severa.infrastructure.adapter.out.ai.AiCircuitBreaker;
import com.upt.severa.infrastructure.adapter.out.ai.ResilientAiAdapter;
import com.upt.severa.infrastructure.adapter.out.ai.circuit.ClosedState;
import com.upt.severa.infrastructure.adapter.out.ai.circuit.HalfOpenState;
import com.upt.severa.infrastructure.adapter.out.ai.circuit.OpenState;
import com.upt.severa.infrastructure.adapter.out.ai.strategy.AiProviderStrategy;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CircuitBreakerTest {

    @Test
    void stateAndStrategyPatternsRouteToFallbackAndRecover() throws InterruptedException {
        AtomicBoolean primaryUp = new AtomicBoolean(false);
        AtomicInteger primaryCalls = new AtomicInteger(0);

        AiProviderStrategy primary = new AiProviderStrategy() {
            @Override public String getStrategyName() { return "ProjectSevera"; }
            @Override public AiHealthStatus healthCheck() {
                return new AiHealthStatus(primaryUp.get(), "severa", "llama_server", primaryUp.get(), 1, 1, "g1");
            }
            @Override public int indexDocument(Document d, byte[] b) { return 1; }
            @Override public void deleteDocument(String id, int v) {}
            @Override public QueryResult query(String q, List<Document> docs, int k, McpToolResult mcp) {
                primaryCalls.incrementAndGet();
                if (!primaryUp.get()) {
                    throw new AiEngineUnavailableException("Severa offline");
                }
                return new QueryResult("Respuesta de Severa [1].", false, List.of(), mcp, "Qwen2.5-14B", 5, 20, "g1");
            }
        };

        AiProviderStrategy fallback = new AiProviderStrategy() {
            @Override public String getStrategyName() { return "Respaldo API IA"; }
            @Override public AiHealthStatus healthCheck() {
                return new AiHealthStatus(true, "fallback", "groq", true, 1, 1, "g1");
            }
            @Override public int indexDocument(Document d, byte[] b) { return 1; }
            @Override public void deleteDocument(String id, int v) {}
            @Override public QueryResult query(String q, List<Document> docs, int k, McpToolResult mcp) {
                return new QueryResult("Respuesta de respaldo [1].", false, List.of(), mcp, "llama-3.3-70b", 3, 12, "g1");
            }
        };

        AuditLogPort noopAudit = (e, a, o, d) -> {};
        AiCircuitBreaker cb = new AiCircuitBreaker(2, 1000L);
        assertInstanceOf(ClosedState.class, cb.getCurrentStateObject());

        ResilientAiAdapter adapter = new ResilientAiAdapter(primary, fallback, true, cb, noopAudit);

        QueryResult r1 = adapter.query("Pregunta 1", List.of(), 3, null);
        assertInstanceOf(ClosedState.class, cb.getCurrentStateObject());
        QueryResult r2 = adapter.query("Pregunta 2", List.of(), 3, null);
        assertTrue(r1.modelUsed().contains("Respaldo"));
        assertTrue(r2.modelUsed().contains("Respaldo"));
        assertInstanceOf(OpenState.class, cb.getCurrentStateObject());
        assertEquals(2, primaryCalls.get());

        // Mientras está OPEN, se evita tocar el primario (ganancia de rendimiento O(1))
        adapter.query("Pregunta 3", List.of(), 3, null);
        assertEquals(2, primaryCalls.get());

        // Al pasar openDurationMs cambia a HalfOpenState, y tras éxito vuelve a ClosedState
        Thread.sleep(1050L);
        assertInstanceOf(HalfOpenState.class, cb.getCurrentStateObject());
        primaryUp.set(true);
        QueryResult r4 = adapter.query("Pregunta 4", List.of(), 3, null);
        assertEquals("Qwen2.5-14B", r4.modelUsed());
        assertInstanceOf(ClosedState.class, cb.getCurrentStateObject());
    }

    @Test
    void throwsUnavailableWhenFallbackDisabled() {
        AiProviderStrategy downPrimary = new AiProviderStrategy() {
            @Override public String getStrategyName() { return "ProjectSevera"; }
            @Override public AiHealthStatus healthCheck() { return new AiHealthStatus(false, "severa", "none", false, 0, 0, "g0"); }
            @Override public int indexDocument(Document d, byte[] b) { throw new AiEngineUnavailableException("down"); }
            @Override public void deleteDocument(String id, int v) {}
            @Override public QueryResult query(String q, List<Document> docs, int k, McpToolResult mcp) {
                throw new AiEngineUnavailableException("down");
            }
        };
        ResilientAiAdapter strictAdapter = new ResilientAiAdapter(
                downPrimary, downPrimary, false, new AiCircuitBreaker(2, 30000L), (e, a, o, d) -> {});

        assertThrows(AiEngineUnavailableException.class, () -> strictAdapter.query("q", List.of(), 3, null));
    }
}
