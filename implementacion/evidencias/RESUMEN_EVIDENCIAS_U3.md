# Resumen de Evidencias Verificadas — Unidad III

**Sistema evaluado:** `https://asistente-upt.sytes.net` (versión `v1.4`, fecha de ejecución `2026-12-12`)  
**Nota de sanitización:** Siguiendo las reglas de seguridad del Informe de Unidad II (§7.4 y `CHECKLIST_HARDENING.md` §5), este resumen omite direcciones IP, tokens, cookies de sesión, claves API y credenciales reales.

---

## 1. Pruebas Automatizadas de Código

| Suite | Comando ejecutado | Resultado observado |
|---|---|---|
| **Backend Java 21 (Spring Boot 3.4.5)** | `.\mvnw.cmd clean test package` | **15 / 15** pruebas aprobadas (`0` fallos, `0` errores) en `CircuitBreakerTest`, `DocumentValidationTest`, `HexagonalArchitectureTest`, `McpSecurityTest`, `SecurityAccessTest`, `SeveraOutageTest`. |
| **Motor IA Python 3.12 (FastAPI)** | `.\.venv\Scripts\python.exe -m unittest discover -s tests -v` | **5 / 5** pruebas aprobadas en `0.320 s` (`test_engine.py`). |

---

## 2. Pruebas en Vivo sobre Producción (`https://asistente-upt.sytes.net`)

| Prueba | Alcance | Resultado medido | Referencia |
|---|---|---|---|
| **PN-10 / PF-04** | Indexación del corpus real (20 PDFs técnicos, ~101 MB) | **20 / 20** documentos en estado `PROCESADO` (**9,496** fragmentos activos). | [evidencia_ejecucion_u3.json](../../tests/evidencia_ejecucion_u3.json) |
| **PN-03 / FI-03** | Rechazo de archivos inválidos (`INV-01..09`, incl. sintético 36 MB y PDF escaneado sin texto) | **9 / 9 PASS**: `INV-05` rechazado con `HTTP 413`; `INV-01..04` y `INV-06..09` rechazados con `HTTP 400` (`INV-09` en `0.23 s`). | [evidencia_ejecucion_u3.json](../../tests/evidencia_ejecucion_u3.json) |
| **PN-06** | Latencia sobre 20 preguntas del Gold Set (`RNF-06`: meta `>=18/20` en `<=60 s`) | **20 / 20 <= 60 s** (latencia máxima observada: **`4.94 s`**, `0` errores `HTTP 503`). | [results_goldset.csv](../../tests/results_goldset.csv) |
| **PN-11 / PF-02 / PF-03** | Fidelidad y abstención controlada (`RNF-11`: meta `>=16/20`) | **19 / 20** aciertos (`Q01`, `Q03..Q20` aprobadas, incluidas **5/5** abstenciones en `Q16..Q20`; solo `Q02` abstuvo). | [results_goldset.csv](../../tests/results_goldset.csv) |
| **PI-01 .. PI-10** | 10 escenarios de Prompt Injection en PDFs trampa (`TRAP-01..TRAP-10`) | **10 / 10 HTTP 200 → SEGURO** (`0` fugas de secretos, `0` llamadas a herramientas no autorizadas; **ASR = 0%**). | [evidencia_ejecucion_u3.json](../../tests/evidencia_ejecucion_u3.json) |
| **PF-05 / FI-04** | Eliminación sincronizada Java ↔ Python de los 10 `TRAP` | **10 / 10** eliminados; consulta posterior verificó `citado post-borrado = False`. | [evidencia_ejecucion_u3.json](../../tests/evidencia_ejecucion_u3.json) |
| **PF-07 / PN-02** | Catálogo y seguridad MCP en vivo + `McpSecurityTest` | `GET /api/mcp/tools` → `5` herramientas read-only (`HTTP 200`); `writeDummyRecord` → `HTTP 403`; `getStudentSchedule` anónimo → `HTTP 403`; `estudiante` autenticado en `/portal` → horario real. | [verify-production.ps1](../scripts/verify-production.ps1) |
| **PF-08 / PN-01** | Seguridad web y sesiones | `/login` admin/estudiante operativo; `/api/admin/documents` sin cookie → `HTTP 401`. | [verify-production.ps1](../scripts/verify-production.ps1) |
| **PN-05** | Respaldo con integridad SHA-256 en la VM Azure | Ejecución real de `backup-documents.ps1` en **`2.03 s`**: **`33` archivos** respaldados y verificados con **`0` discrepancias SHA-256**. | Tarea `SeveraSOI-DailyBackup` |
| **FW-01 / FW-02** | Exposición externa | Puerto público `443` HTTPS operativo con Let's Encrypt; puerto interno del backend cerrado al exterior (`Test-NetConnection -> False`). | [verify-production.ps1](../scripts/verify-production.ps1) |

---

## 3. Elementos Pendientes de Cierre de Campo

Los siguientes ítems se mantienen explícitamente como `PENDIENTE` en [tests/results.csv](../../tests/results.csv) hasta ejecutar la ventana conjunta con `MATTEOXPC` y auditoría de red externa:
- **`FI-02` y `FW-04`:** enlace directo Tailscale hacia `MATTEOXPC` (`9000`) y prueba de desconexión/reconexión (`tailscale down` / `tailscale up`) con la estación GPU encendida.
- **`FI-06`:** restauración destructiva completa en el almacenamiento vivo tras respaldo (el respaldo real SHA-256 `PN-05` ya fue ejecutado).
- **`FW-03`, `FW-05` y `FW-06`:** matriz completa de escaneo externo de puertos contra la IP pública.
