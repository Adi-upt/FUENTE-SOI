# Arquitectura del Sistema y Control de Cambios (Unidad II → Unidad III)

**Proyecto:** Chatbot RAG + MCP con ProjectSevera  
**Curso:** Sistemas Operativos I · UPT 2026-II · **Docente:** Dr. Renzo Alberto Taco Coayla

---

## 1. Estilo Arquitectónico y Patrones Utilizados

1. **Arquitectura Hexagonal (Puertos y Adaptadores):**
   - **Dominio (`com.upt.severa.domain`):** entidades y reglas puras (`Document`, `DocumentStatus`, `Citation`, `QueryResult`, `McpToolResult`, `AiHealthStatus`, `TraceStep`) sin dependencias de Spring Framework (verificado automáticamente por `HexagonalArchitectureTest`).
   - **Aplicación (`com.upt.severa.application`):** casos de uso (`AskQuestionUseCase`, `ManageDocumentUseCase`, `QueryMcpToolUseCase`) y puertos de salida (`AiProcessingPort`, `DocumentRepositoryPort`, `McpToolPort`, `AuditLogPort`, `SupportTicketPort`).
   - **Infraestructura (`com.upt.severa.infrastructure`):** controladores Web/REST, seguridad (`SecurityConfig`), persistencia local (`FileDocumentRepositoryAdapter`), cliente HTTP IA (`PythonAiAdapter`, `ResilientAiAdapter`) y servidor MCP local (`LocalMcpServer`).
2. **Circuit Breaker (Patrón Arquitectónico):** protege al backend frente a caídas de `MATTEOXPC` o interrupciones de Tailscale con umbral configurable (`AI_CIRCUIT_FAILURE_THRESHOLD=2`) y ventana de recuperación (`AI_CIRCUIT_OPEN_DURATION_MS=30000`).
3. **Patrón State (`circuit/{CircuitState, ClosedState, OpenState, HalfOpenState}`):** modela formalmente los tres estados del Circuit Breaker (`CLOSED`, `OPEN`, `HALF_OPEN`) evitando condicionales dispersos.
4. **Patrón Strategy:**
   - **Backend Java (`strategy/{AiProviderStrategy, ProjectSeveraStrategy, FallbackApiStrategy}`):** permite alternar limpiamente entre el nodo principal en `MATTEOXPC` y el motor de respaldo API en la VM Azure sin modificar los casos de uso.
   - **Motor Python (`LlmGenerationStrategy`):** selecciona en arranque entre `LlamaServerStrategy`, `GroqStrategy`, `GeminiStrategy` y `ExtractiveStrategy`.
5. **Patrón Template Method (`AbstractRagQueryTemplate`):** fija de forma invariante los 5 pasos del flujo RAG + MCP (`execute()`), garantizando validación de entrada, verificación de permisos antes de consultar datos personales, cruce obligatorio de citas activas, abstención controlada y auditoría.

*(No se añadieron patrones adicionales fuera de estos cuatro para mantener la claridad arquitectónica y trazabilidad directa con los requisitos de Unidad II.)*

---

## 2. Control de Cambios (Diseño U2 → Implementación U3)

Cada ajuste realizado respecto al Informe de Unidad II responde a restricciones operativas reales de la puesta en producción y está documentado para trazabilidad:

| Ítem | Diseño planteado en Unidad II | Implementación verificada en Unidad III | Justificación técnica y aislamiento |
|---|---|---|---|
| **VM en Azure** | `MATTEO-01` (Azure) | `PARIGUANA-S01` (Windows Server 2022, IP Tailscale `100.126.49.88`) | La cuenta Azure de `MATTEO-01` agotó créditos disponibles; se migró a VM Azure del integrante Emerson manteniendo exactamente Windows Server 2022 + IIS + Java 21 + Tailscale. |
| **Directorio y puertos en VM Azure** | `C:\ProjectSevera`, puerto `8080` / `8000` | `C:\SeveraSOI\`, Java en `127.0.0.1:9080`, Fallback IA en `127.0.0.1:9001`, sitio IIS `severa-soi` (`id=8`) | `PARIGUANA-S01` aloja sitios IIS e infraestructura previa de otro proyecto (`wawawaw`, `8080`, `5055`). Se aislaron directorios, puertos y tareas programadas para evitar colisiones. |
| **Puerto del nodo IA en `MATTEOXPC`** | FastAPI en puerto `8000` | Nodo dedicado en `100.90.5.42:9000` (`C:\SeveraSOI-Node`) | Evita conflicto con servicios locales existentes de `MATTEOXPC` (`5000`, `5055`, `8000`) conservando el enlace exclusivo por Tailscale (`FW-04`). |
| **Motor de respaldo ante indisponibilidad de `MATTEOXPC`** | Aviso simple cuando Severa está apagado (`RNF-04`) | **Circuit Breaker (State) + Strategy**: conmuta a `ai-fallback` (`127.0.0.1:9001`) con Groq (`openai/gpt-oss-120b`), o devuelve indisponibilidad en ≤ 10 s si ambos fallan | Garantiza continuidad operativa de `https://asistente-upt.sytes.net` cuando `MATTEOXPC` está apagada, manteniendo la arquitectura de `MATTEOXPC` como nodo primario en cuanto se conecta. |
| **Límite de carga PDF (`RNF-03`)** | 15 MB – 50 MB | **35 MiB** (`36,700,160` bytes) en Java e IIS (`maxAllowedContentLength=41943040`) | Permite indexar íntegro el corpus de 20 manuales técnicos reales (el mayor, *Debian Handbook*, pesa `28.07 MB`) bloqueando archivos `> 35 MB` (`INV-05` → `HTTP 413`). |
| **Herramientas MCP de solo lectura** | `getDocumentIndexStatus` y `getServiceStatus` | Mantiene ambas + `getAcademicCalendar` (públicas), y añade `getStudentSchedule` y `getStudentTramites` protegidas por sesión `STUDENT`/`ADMIN` | Demuestra control de identidad MCP y aislamiento de datos de terceros exigido por `RF-07` y `RNF-02`. |
| **Recuperación vectorial e idioma** | `multilingual-e5-small` + FAISS CPU | Híbrido **BM25 (75%) + coseno L2 hash-2048 (25%) + expansión bilingüe determinística ES→EN + preservación de tokens numéricos de 1 dígito** (con soporte opcional para `e5`/FAISS) | Con 19/20 PDFs en inglés y consultas en español, evita el consumo de RAM extra en la VM Azure (8 GB compartidos) y logra en `v1.9` sobre `MATTEOXPC` (`Qwen2.5-14B-Instruct`) **19/20 automático / 20/20 reales** (validando `Q05` en `DOC-20`), máx. `9.9 s`, mediana `3.81 s` y `0` alucinaciones. |
| **Segmentación documental (`v1.9`)** | Índice plano único | Campo opcional `folder` en `Document` y `ConversationContext` (retrocompatible, default `"Manuales Técnicos"`); filtrado en `AbstractRagQueryTemplate` sobre `activeDocuments` | Permite crear carpetas/colecciones desde `/admin` y filtrar búsquedas desde `/asistente` y `/portal` sin contaminar los 20 manuales oficiales ni modificar el contrato Python. |
| **Experiencia de producto y citas (`v1.6`–`v1.8`)** | Respuestas de texto simple | Guía conversacional de 0 tokens (`assistant-guide`/`courtesy`/`session-identity`), omisión de búsqueda PDF cuando responde MCP, Markdown seguro anti-XSS y citas PDF clicables `/file#page=N` | Elimina citas fantasma en consultas MCP, protege frente a XSS y permite verificar la página exacta en un clic. |
| **Estilos de interfaz web (`index.html` / app)** | Prototipo Bootstrap | **Bootstrap 5.3.3 autoalojado** (`/css/bootstrap.min.css`) + hoja de tema Figma (`figma-theme.css`) | Elimina dependencia de CDN externos (`cdn.jsdelivr.net`), garantizando renderizado consistente incluso bajo restricciones DNS. |
