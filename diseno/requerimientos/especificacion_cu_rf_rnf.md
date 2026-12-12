# Especificación y Trazabilidad de Requerimientos (CU, RF y RNF)

**Fuente:** Informe de Unidad II (Sección 4, Tablas 1–3) y resultados verificados en Unidad III (`tests/results.csv`).

---

## 1. Casos de Uso (CU-01 .. CU-04)

| ID | Caso de uso | Actores | Estado en U3 |
|---|---|---|---|
| **CU-01** | Consultar asistente IA con citas o abstención controlada | Usuario público / Estudiante / Administrador | Implementado y validado en `AskQuestionService` (`AbstractRagQueryTemplate`) y `/api/chat/query`. |
| **CU-02** | Gestionar documentación PDF oficial (alta, estado, baja sincronizada) | Administrador (`ROLE_ADMIN`) | Implementado en `ManageDocumentService`, `/api/admin/documents` y `/admin`. |
| **CU-03** | Consultar herramientas MCP de solo lectura (extiende CU-01) | Sistema / Estudiante autenticado | Implementado en `QueryMcpToolService` + `LocalMcpServer` (JSON-RPC 2.0 `2025-06-18`). |
| **CU-04** | Iniciar y cerrar sesión institucional | Administrador / Estudiante | Implementado en `SecurityConfig` (`/login`, `/logout`, `/portal`, `/admin`). |

---

## 2. Requerimientos Funcionales (RF-01 .. RF-08)

| ID | Requerimiento | Implementación y verificación U3 |
|---|---|---|
| **RF-01** | Permitir consultas en lenguaje natural sin crear cuenta pública. | `/` y `/asistente` + `POST /api/chat/query` accesibles sin sesión; verificado en vivo (`PF-01`, `PN-06` 20/20). |
| **RF-02** | Recuperar fragmentos relevantes de PDFs vigentes y mostrar citas con documento y página. | `Citation(chunkId, documentId, version, title, page, snippet, score)` devuelto y mostrado en UI (`PF-02`, `Q03` → `DOC-02 p. 42`). |
| **RF-03** | Abstención controlada sin inventar respuestas ante evidencia insuficiente. | Validación de umbral + prompt anti-alucinación + botón de derivación humana (`PF-03`: 5/5 en `Q16..Q20`). |
| **RF-04** | Carga, persistencia física, metadatos e listado de PDFs por administrador autenticado. | `FileDocumentRepositoryAdapter` (`storage/` + `metadata.json`) + `POST /api/admin/documents` (`PF-04`: 20/20 PDFs). |
| **RF-05** | Eliminación sincronizada de PDFs y fragmentos en el índice vectorial. | Eliminación lógica en `metadata.json` + `DELETE /api/v1/documents/{id}` en Python (`PF-05`: 10/10 eliminados, `0` citas post-borrado). |
| **RF-06** | Ciclo de estados identificable (`PENDIENTE`, `PROCESADO`, `ERROR`, `ELIMINADO`). | Transiciones en `ManageDocumentService` y propagación HTTP `400` (`PF-06`, `INV-09`). |
| **RF-07** | Extensión mediante herramientas MCP autorizadas de solo lectura. | 5 herramientas declaradas en `GET /api/mcp/tools`, sin escritura (`PF-07`). |
| **RF-08** | Autenticación y cierre de sesión con protección de rutas administrativas y de portal. | BCrypt + roles `ADMIN` y `STUDENT` (`PF-08`, `SecurityAccessTest` 4/4). |

---

## 3. Requerimientos No Funcionales (RNF-01 .. RNF-11)

| ID | Atributo / Métrica objetivo (U2) | Evidencia U3 |
|---|---|---|
| **RNF-01** | Control de acceso administrativo (`10/10` sin cookie rechazados) | `PN-01`: `SecurityAccessTest` + `HTTP 401` en `/api/admin/documents` y `302` en `/admin`. |
| **RNF-02** | Lista blanca y esquema estricto MCP (`10/10` no autorizadas rechazadas) | `PN-02`: `11/11` llamadas inválidas rechazadas con `403` en `McpSecurityTest` + `verify-production.ps1`. |
| **RNF-03** | Integridad de carga (`INV-01..09` rechazados; límite 35 MiB; firma `%PDF-`/`%%EOF`; sin `/JavaScript`) | `PN-03`: **9/9 PASS** en vivo (`413` para >35 MB, `400` para corruptos/JS/sin texto). |
| **RNF-04** | Disponibilidad y tolerancia a fallos de ProjectSevera (`≤ 10 s`, sin inventar respuesta) | `PN-04`: Circuit Breaker (`State` + `Strategy`) conmuta a respaldo API o responde `503` controlado (`SeveraOutageTest`). |
| **RNF-05** | Respaldo y recuperación verificable con hashes SHA-256 (`Retention=7`) | `PN-05`: tarea diaria `02:00` + ejecución real `2.03 s`, **33 archivos** con `0` discrepancias SHA-256. |
| **RNF-06** | Rendimiento: `≥ 18/20` consultas completadas en `≤ 60 s` | `PN-06`: **20/20 ≤ 60 s** (máximo medido `4.94 s`). |
| **RNF-07** | Usabilidad: consulta y verificación de cita en `≤ 3` acciones principales | `PN-07`: flujo en `/` y `/asistente` (escribir → enviar → ver cita/traza). |
| **RNF-08** | Mantenibilidad: arquitectura hexagonal, dominio sin dependencias de framework | `PN-08`: verificado por `HexagonalArchitectureTest`. |
| **RNF-09** | Interoperabilidad: respuestas Java↔Python conformes al contrato JSON/OpenAPI | `PN-09`: `test_engine.py` (`5/5`) + `20/20` respuestas conformes en vivo. |
| **RNF-10** | Escalabilidad documental: incorporar 20 PDFs sin modificar código | `PN-10`: **20/20 PDFs** (`101 MB` / `9,496` fragmentos) indexados desde UI/API sin tocar código. |
| **RNF-11** | Calidad RAG: `≥ 16/20` respuestas sustentadas en el Gold Set | `PN-11`: **19/20** aciertos en vivo (`results_goldset.csv`) y **0% ASR** frente a `PI-01..10`. |
