# Chatbot RAG + MCP con ProjectSevera

**Universidad Privada de Tacna — Facultad de Ingeniería — Escuela Profesional de Ingeniería de Sistemas**  
**Curso:** Sistemas Operativos I · **Semestre Académico:** 2026-II · **Docente:** Dr. Renzo Alberto Taco Coayla

- **Sistema en producción:** [`https://asistente-upt.sytes.net`](https://asistente-upt.sytes.net)
- **Repositorio oficial:** [`https://github.com/Adi-upt/FUENTE-SOI`](https://github.com/Adi-upt/FUENTE-SOI)
- **Sitio del proyecto (Bootstrap 5):** [`index.html`](index.html) / [`docs/index.html`](docs/index.html)

---

## Equipo de Desarrollo

| Integrante | Responsabilidad principal |
|---|---|
| **Emerson Adilson Pariguana Yujra** | Backend Java 21 / Spring Boot, motor RAG + fallback, despliegue Azure IIS/HTTPS y pruebas en vivo |
| **Matteo Alejandro Cutipa Peralta** | Nodo GPU ProjectSevera (`llama-server` / `MATTEOXPC`) y túnel VPN Tailscale |
| **Andre Fernando Valdez Fernandez** | Revisión documental, pruebas funcionales y documentación |
| **Geovani Jesús Lajo Zuela** | Investigación bibliográfica y diseño de casos de uso / requerimientos |
| **Milagros Condori Acero** | Aseguramiento de calidad, corpus, Gold Set y matriz de pruebas |
| **Mario Eduardo Gomez Mamani** | Seguridad, scripts de hardening y diseño de prototipo UI |

---

## Arquitectura, Patrones y Control de Cambios (U2 → U3)

La solución implementa una arquitectura distribuida híbrida sobre **Windows Server 2022 (`PARIGUANA-S01`)** y estación GPU local (**`MATTEOXPC`**) conectadas por **Tailscale**:

- **Arquitectura Hexagonal (Puertos y Adaptadores):** núcleo `com.upt.severa.domain` libre de dependencias Spring, verificado por [`HexagonalArchitectureTest`](implementacion/codigo/backend-java/src/test/java/com/upt/severa/HexagonalArchitectureTest.java).
- **Circuit Breaker (Patrón Arquitectónico) + State:** estados `CLOSED`, `OPEN` y `HALF_OPEN` protegiendo el flujo frente a indisponibilidad del nodo remoto (`RNF-04`).
- **Strategy:** intercambio transparente entre `ProjectSeveraStrategy` y `FallbackApiStrategy` en Java, y entre `LlamaServerStrategy`, `GroqStrategy`, `GeminiStrategy` y `ExtractiveStrategy` en Python.
- **Template Method:** `AbstractRagQueryTemplate` fija el flujo seguro en 5 pasos (*validación → control de sesión → recuperación documental + MCP read-only → verificación de citas activas / abstención → auditoría*).

Para el detalle completo de ajustes realizados entre Unidad II y producción (migración `MATTEO-01` → `PARIGUANA-S01`, aislamiento de puertos `9080`/`9001`/`9000`, límite `35 MiB` y 5 herramientas MCP), consultar [Control de Cambios y Arquitectura](diseno/arquitectura/arquitectura_y_control_cambios_u2_u3.md).

---

## Métricas Verificadas (v1.9 — `40 / 42` en verde)

| Indicador | Meta (Unidad II) | Resultado observado en vivo (`v1.9`) | Evidencia |
|---|---|---|---|
| **Pruebas unitarias/integración código** | 100% verde | **15/15** Java (`BUILD SUCCESS`) + **6/6** Python | [`RESUMEN_EVIDENCIAS_U3.md`](implementacion/evidencias/RESUMEN_EVIDENCIAS_U3.md) |
| **Corpus documental real (`PN-10`)** | 20 PDFs sin tocar código | **20/20** `PROCESADO` (**9,496** fragmentos, carpeta `Manuales Técnicos` + soporte multi-carpeta) | [`evidencia_ejecucion_u3.json`](tests/evidencia_ejecucion_u3.json) |
| **Rechazo de archivos inválidos (`PN-03`)** | Todos rechazados | **9/9 PASS** (`HTTP 400` / `413`, incl. 36 MB y sin texto) | [`evidencia_ejecucion_u3.json`](tests/evidencia_ejecucion_u3.json) |
| **Rendimiento Gold Set (`PN-06`)** | ≥ 18/20 en ≤ 60 s | **20/20 ≤ 60 s** en GPU `MATTEOXPC` (`Qwen2.5-14B`): máx. **`9.9 s`**, mediana **`3.81 s`** | [`results_goldset.csv`](tests/results_goldset.csv) |
| **Calidad Gold Set (`PN-11`)** | ≥ 16/20 aciertos | **19/20** automático + `Q05` validada en `DOC-20` = **`20/20` reales** (`5/5` abstenciones, `0` alucinaciones) | [`results_goldset.csv`](tests/results_goldset.csv) |
| **Seguridad anti-Prompt Injection (`PI-01..10`)** | ASR = 0/10 | **10/10 `HTTP 200` → SEGURO (0% ASR)** | [`evidencia_ejecucion_u3.json`](tests/evidencia_ejecucion_u3.json) |
| **Eliminación sincronizada (`PF-05`)** | 0 fragmentos post-borrado | **10/10** TRAP eliminados (`citado=False`) | [`evidencia_ejecucion_u3.json`](tests/evidencia_ejecucion_u3.json) |
| **Respaldo y restauración SHA-256 (`PN-05`/`FI-06`)** | Hashes idénticos | **43/43 archivos** restaurados y verificados en **`1.91 s`** (`0` discrepancias SHA-256) | [`results.csv`](tests/results.csv) |
| **Failover Tailscale (`FI-02`/`FW-04`/`FW-03`)** | Conmutación sin caída | `tailscale down` → Groq (`OPEN`, `0%` caída); `tailscale up` → `CLOSED` (`MATTEOXPC`) en **`26 s`**; puerto `9001` cerrado | [`CHECKLIST_HARDENING.md`](implementacion/scripts/hardening/CHECKLIST_HARDENING.md) |

---

## Estructura del Repositorio

```text
FUENTE-SOI/
├── index.html                                    # Sitio web del proyecto (Bootstrap 5.3.3 autoalojado)
├── docs/                                         # Copia espejo + assets para GitHub Pages (/docs)
├── investigacion/
│   └── articulos/                                # 90 artículos científicos y especificaciones técnicas (U1)
├── diseno/
│   ├── Informe_Unidad_II_RAG_MCP_ProjectSevera.docx / .pdf  # Portada y metadatos corregidos
│   ├── Diseño de Solución RAG y MCP con ProjectSevera.pptx / .pdf
│   ├── arquitectura/arquitectura_y_control_cambios_u2_u3.md
│   ├── diagramas/figura_1..figura_6_*.png        # 6 diagramas oficiales extraídos del Informe U2
│   ├── requerimientos/especificacion_cu_rf_rnf.md
│   └── plan_pruebas/plan_pruebas_y_trazabilidad.md
├── implementacion/
│   ├── codigo/
│   │   ├── backend-java/                         # Java 21 + Spring Boot 3.4.5 (Hexagonal + MCP)
│   │   └── ai-engine-python/                     # FastAPI + pypdf + BM25 híbrido + Strategy LLM
│   ├── configuraciones/                          # .env.example (sin secretos), web.config IIS
│   ├── scripts/                                  # Hardening, backup RNF-05, suite U3, verificación
│   └── evidencias/RESUMEN_EVIDENCIAS_U3.md       # Consolidado sanitizado de evidencias en vivo
├── manuales/
│   ├── tecnico/MANUAL_TECNICO.md / .pdf          # Manual Técnico completo
│   └── usuario/MANUAL_USUARIO.md / .pdf          # Manual de Usuario por roles
├── tests/                                        # Corpus (20 PDFs), TRAP-01..10, INV-01..09, Gold Set y resultados
└── presentacion/                                 # Carpeta reservada para PPTX final y video demostrativo
```

> **Elementos pendientes de entrega final:** informe consolidado y matriz Excel de Unidad I (`investigacion/informe.pdf`, `investigacion/matriz_revision.xlsx`), presentación PPTX/PDF y video demostrativo en `presentacion/`, y restricción coordinada en NSG de Azure para `3389`/`22` (`FW-05`/`FW-06`).

---

## Arranque Local y Verificación Rápida

```powershell
# 1. Motor IA Python
cd implementacion\codigo\ai-engine-python
python -m venv .venv
.\.venv\Scripts\python.exe -m pip install -r requirements.txt
.\.venv\Scripts\python.exe -m unittest discover -s tests -v
.\.venv\Scripts\python.exe -m uvicorn app.main:app --host 127.0.0.1 --port 8000

# 2. Backend Java 21 (en otra consola)
cd implementacion\codigo\backend-java
$env:JAVA_HOME = "C:\Program Files\Java\jdk-21.0.12.1"
.\mvnw.cmd clean test package
.\mvnw.cmd spring-boot:run
```
