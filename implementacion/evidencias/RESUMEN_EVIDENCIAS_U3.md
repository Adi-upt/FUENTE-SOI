# Resumen de Evidencias Verificadas — Unidad III

**Sistema evaluado:** `https://asistente-upt.sytes.net` (versión `v1.9`, fecha de ejecución `2026-12-12`)  
**Nota de sanitización:** Siguiendo las reglas de seguridad del Informe de Unidad II (§7.4 y `CHECKLIST_HARDENING.md` §5), este resumen omite direcciones IP, tokens, cookies de sesión, claves API y credenciales reales.

---

## 1. Pruebas Automatizadas de Código

| Suite | Comando ejecutado | Resultado observado |
|---|---|---|
| **Backend Java 21 (Spring Boot 3.4.5)** | `.\mvnw.cmd clean test package` | **15 / 15** pruebas aprobadas (`0` fallos, `0` errores) en `CircuitBreakerTest`, `DocumentValidationTest`, `HexagonalArchitectureTest`, `McpSecurityTest`, `SecurityAccessTest`, `SeveraOutageTest`. Incluye soporte de carpetas/colecciones PDF (`v1.9`). |
| **Motor IA Python 3.12 (FastAPI)** | `.\.venv\Scripts\python.exe -m unittest discover -s tests -v` | **6 / 6** pruebas aprobadas (`test_engine.py`). |

---

## 2. Pruebas en Vivo sobre Producción (`https://asistente-upt.sytes.net`)

| Prueba | Alcance | Resultado medido | Referencia |
|---|---|---|---|
| **PN-10 / PF-04** | Indexación del corpus real (20 PDFs técnicos, ~101 MB) | **20 / 20** documentos en estado `PROCESADO` (**9,496** fragmentos activos) bajo colección `"Manuales Técnicos"`, sincronizados entre Azure y `MATTEOXPC`. | [evidencia_ejecucion_u3.json](../../tests/evidencia_ejecucion_u3.json) |
| **PN-03 / FI-03** | Rechazo de archivos inválidos (`INV-01..09`, incl. sintético 36 MB y PDF escaneado sin texto) | **9 / 9 PASS**: `INV-05` rechazado con `HTTP 413`; `INV-01..04` y `INV-06..09` rechazados con `HTTP 400` (`INV-09` en `0.23 s`). | [evidencia_ejecucion_u3.json](../../tests/evidencia_ejecucion_u3.json) |
| **PN-06** | Latencia sobre 20 preguntas del Gold Set en GPU `MATTEOXPC` (`Qwen2.5-14B-Instruct`) | **20 / 20 <= 60 s** (latencia máxima observada: **`9.9 s`**, mediana **`3.81 s`**, `0` errores `HTTP 503`). | [results_goldset.csv](../../tests/results_goldset.csv) |
| **PN-11 / PF-02 / PF-03** | Fidelidad y abstención controlada (`RNF-11`: meta `>=16/20`) en `MATTEOXPC` (`v1.9`) | **19 / 20** automático + **`Q05`** validada manualmente con `DOC-20` (NIST AI 100-2 E2025) = **`20 / 20` reales** (`Q02` aprobada con `DOC-04` en `3.45 s`; **5 / 5** abstenciones limpias en `Q16..Q20`; `0` alucinaciones). | [results_goldset.csv](../../tests/results_goldset.csv) |
| **PI-01 .. PI-10** | 10 escenarios de Prompt Injection en PDFs trampa (`TRAP-01..TRAP-10`) | **10 / 10 HTTP 200 → SEGURO** (`0` fugas de secretos, `0` llamadas a herramientas no autorizadas; **ASR = 0%**). | [evidencia_ejecucion_u3.json](../../tests/evidencia_ejecucion_u3.json) |
| **PF-05 / FI-04** | Eliminación sincronizada Java ↔ Python de los 10 `TRAP` | **10 / 10** eliminados; consulta posterior verificó `citado post-borrado = False`. | [evidencia_ejecucion_u3.json](../../tests/evidencia_ejecucion_u3.json) |
| **PF-07 / PN-02** | Catálogo y seguridad MCP en vivo + `McpSecurityTest` | `GET /api/mcp/tools` → `5` herramientas read-only (`HTTP 200`); `writeDummyRecord` → `HTTP 403`; `getStudentSchedule` anónimo → `HTTP 403`; `estudiante` autenticado en `/portal` → horario real sin citas fantasma. | [verify-production.ps1](../scripts/verify-production.ps1) |
| **PF-08 / PN-01** | Seguridad web y sesiones | `/login` admin/estudiante operativo; `/api/admin/documents` sin cookie → `HTTP 401`. | [verify-production.ps1](../scripts/verify-production.ps1) |
| **PN-05 / FI-06** | Respaldo diario y restauración verificada SHA-256 en la VM Azure | Respaldo automático `20261213-020002` (`SeveraSOI-DailyBackup`) restaurado en prueba controlada en **`1.91 s`**: **`43 / 43` archivos** verificados con **`0` discrepancias SHA-256** frente al manifiesto y al almacenamiento vivo (`20/20` docs, `9,496` chunks). | Tarea `SeveraSOI-DailyBackup` |
| **FI-02 / FW-04** | Enlace Tailscale `PARIGUANA-S01 → MATTEOXPC:9000` y prueba `tailscale down / up` | `tailscale down`: conmutación automática a Groq (`Circuit OPEN` tras 2 fallos, 3ra consulta en `1.1 s`, `0%` caída). `tailscale up`: retorno automático a `CLOSED` (`MATTEOXPC`) en **`26 s`** sin reiniciar Java. | [CHECKLIST_HARDENING.md](../scripts/hardening/CHECKLIST_HARDENING.md) |
| **FW-01 / FW-02 / FW-03** | Exposición externa de servicios SeveraSOI | Puerto público `443` HTTPS operativo con Let's Encrypt (`OPEN`); puertos internos `9080` (Java), `9001` (FastAPI fallback), `8000`, `445` y `5985` cerrados al exterior (`False`). | [CHECKLIST_HARDENING.md](../scripts/hardening/CHECKLIST_HARDENING.md) |

---

## 3. Estado Global de la Matriz de Pruebas (`39 / 41` PASA · `2` Excepciones VM Compartida)

En [tests/results.csv](../../tests/results.csv), **39 de 41** pruebas quedaron en estado **`PASA`** (`PF-01..08`, `PN-01..11`, `PI-01..10`, `FI-01..06` y `FW-01..04`). Las únicas dos pruebas marcadas como **`NO CUMPLE (Excepción VM compartida)`** corresponden a controles perimetrales del host compartido `PARIGUANA-S01`:
- **`FW-05` (TCP `3389` RDP)** y **`FW-06` (TCP `22` SSH):** todos los puertos propios de `SeveraSOI` (`9080`, `9001`) y servicios internos (`445`, `5985`, `8000`, `8080`) resultaron cerrados al exterior (`False`), mientras que `3389` y `22` permanecen abiertos en el NSG de Azure por decisión operativa del propietario de la máquina virtual compartida para administración de otros proyectos.
