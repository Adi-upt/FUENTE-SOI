# Manual Técnico — Chatbot RAG + MCP con ProjectSevera

**Universidad Privada de Tacna — Facultad de Ingeniería — Escuela Profesional de Ingeniería de Sistemas**  
**Curso:** Sistemas Operativos I · **Semestre:** 2026-II · **Docente:** Dr. Renzo Alberto Taco Coayla  
**Versión:** `v1.9` · **URL de producción:** `https://asistente-upt.sytes.net`

---

## 1. Arquitectura y Decisiones de Diseño

### 1.1 Topología Híbrida Distribuida
1. **Nodo Nube Azure (`PARIGUANA-S01`, Windows Server 2022, 8 GB RAM):**
   - **IIS + URL Rewrite + ARR 3.0:** Terminación TLS 1.2/1.3 (certificado Let's Encrypt renovado con `win-acme`), redirección HTTP `80 -> 443`, límite de carga `40 MB` y proxy inverso hacia `127.0.0.1:9080`.
   - **Backend Java 21 + Spring Boot 3.4.5 (`C:\SeveraSOI\app\severa-rag-backend.jar`):** Interfaz Web (Thymeleaf + Bootstrap 5.3.3 autoalojado), API REST, Spring Security (BCrypt, RBAC `ADMIN`/`STUDENT`), gestión documental (`storage/` + `metadata.json`), servidor MCP local de solo lectura (`LocalMcpServer`) y Circuit Breaker hacia el nodo IA.
   - **Motor IA de Respaldo (`C:\SeveraSOI\ai-fallback\`, Python 3.12 + FastAPI en `127.0.0.1:9001`):** Servicio aislado de contingencia que garantiza disponibilidad cuando `MATTEOXPC` no está en línea.
2. **Nodo GPU Local (`MATTEOXPC`, Tailscale IP privada):**
   - **Motor RAG + `llama-server` (`C:\SeveraSOI-Node\`, puerto `9000`):** Alcanzado exclusivamente a través de la VPN Tailscale desde la VM Azure (`FW-04`).

### 1.2 Patrones de Arquitectura y Diseño Aplicados
Para garantizar claridad de mantenimiento y fidelidad con el diseño de Unidad II, la solución utiliza exclusivamente:
- **Arquitectura Hexagonal (Puertos y Adaptadores):** El núcleo `com.upt.severa.domain` carece de dependencias de Spring Framework; `application` define puertos de entrada/salida y casos de uso; `infrastructure` implementa adaptadores Web, repositorio de archivos, clientes HTTP IA y servidor MCP.
- **Circuit Breaker (Patrón Arquitectónico) + Patrón State (`ClosedState`, `OpenState`, `HalfOpenState`):** Supervisa fallos consecutivos (`failureThreshold=2`) y ventana de apertura (`openDurationMs=30000`) hacia `MATTEOXPC`.
- **Patrón Strategy:**
  - En Java (`AiProviderStrategy`): `ProjectSeveraStrategy` (nodo principal) y `FallbackApiStrategy` (respaldo en VM Azure).
  - En Python (`LlmGenerationStrategy`): `LlamaServerStrategy`, `GroqStrategy`, `GeminiStrategy` y `ExtractiveStrategy`.
- **Patrón Template Method (`AbstractRagQueryTemplate`):** Fija el flujo invariante de consulta (`execute()`): validación → atajos conversacionales de 0 tokens (`session-identity`, `assistant-guide`, `assistant-courtesy`, `human-handoff`) → control de autenticación para datos personales → carga y filtrado opcional por carpeta/colección (`folder`) de documentos activos → extensión MCP autorizada → procesamiento IA → filtrado de citas contra documentos vigentes → abstención o entrega → auditoría.

### 1.3 Trazabilidad con el Estado del Arte (Unidad I → Unidad III)

| Decisión técnica | Sustento bibliográfico (APA 7, Unidad I/II) | Materialización en código |
|---|---|---|
| Recuperación híbrida BM25 + densidad vectorial | Robertson & Zaragoza (2009); Wang et al. (2024) | `app/vector_store.py` (BM25 75% + coseno L2 25% + diccionario técnico bilingüe ES→EN + preservación de dígitos de 1 carácter) |
| Abstención controlada ante evidencia insuficiente | Adlakha et al. (2024); Friel et al. (2024) | `AbstractRagQueryTemplate` + `postprocess_llm_output` + umbral `min_score_threshold` + citas PDF clicables `#page=N` |
| Protección anti-Prompt Injection y tratamiento de datos no confiables | Debenedetti et al. (2024); Zhan et al. (2024) | `SYSTEM_PROMPT` de aislamiento + allowlist/esquema MCP en doble capa (`QueryMcpToolService` y `LocalMcpServer`) |
| Protocolo de herramientas de solo lectura | Anthropic (2024, Model Context Protocol); Hou et al. (2025) | `LocalMcpServer` (JSON-RPC 2.0 `2025-06-18`, 5 herramientas read-only; omisión de búsqueda PDF cuando responde MCP) |
| Arquitectura Hexagonal desacoplada | Cockburn (2005) | Verificación automática vía `HexagonalArchitectureTest` |

### 1.4 Control de Cambios (Unidad II → Unidad III)

| Concepto | Especificación U2 | Configuración en Producción U3 (`v1.9`) | Motivo técnico |
|---|---|---|---|
| VM Azure | `MATTEO-01` | `PARIGUANA-S01` | Agotamiento de créditos en la suscripción original; misma arquitectura Windows Server 2022 + IIS + Tailscale. |
| Puertos internos VM | `8080` / `8000` | `9080` (Java) / `9001` (Fallback IA) | Aislamiento estricto respecto a aplicaciones previas alojadas en la misma VM (`wawawaw`, puertos `8080`/`5055`). |
| Puerto nodo GPU | `8000` | `9000` (`C:\SeveraSOI-Node`) | Evita colisiones con servicios locales en `MATTEOXPC`. |
| Límite de carga PDF | 15–50 MB | `35 MiB` (`36,700,160` bytes) | Cubre los 20 manuales reales (hasta `28.07 MB` del manual Debian) manteniendo rechazo rápido `413`. |
| Herramientas MCP | 2 herramientas públicas | 3 públicas + 2 autenticadas por rol | Refuerza demostración de aislamiento RBAC (`STUDENT`/`ADMIN`) sin acceso a datos de terceros. |
| Segmentación documental (`v1.9`) | Índice plano único | Carpetas/colecciones opcionales (`Document.folder`, default `"Manuales Técnicos"`) | Permite aislar corpus de prueba sin contaminar los 20 manuales oficiales ni reindexar `MATTEOXPC`. |
| Experiencia conversacional y citas (`v1.8`) | Texto plano básico | Guía conversacional (`"hola"`/`"ayuda"`), Markdown seguro anti-XSS y citas clicables `/file#page=N` | Mejora la usabilidad de producto final y la verificación directa en el PDF fuente. |

---

## 2. Requisitos y Despliegue

### 2.1 Dependencias de Software
- **Java 21 LTS** (Oracle/Temurin JDK 21) + Maven Wrapper (`mvnw.cmd`).
- **Python 3.12+** con paquetes en `implementacion/codigo/ai-engine-python/requirements.txt` (`fastapi`, `uvicorn`, `pydantic`, `pypdf`, `numpy`, `httpx`, `python-multipart`).
- **Windows Server 2022:** IIS + URL Rewrite 2.1 + Application Request Routing (ARR 3.0) + `win-acme` + Tailscale.

### 2.2 Variables de Entorno (Plantilla Sanitizada)
Configurar mediante variables del sistema o archivo `.env` protegido por ACLs (nunca subir valores reales al repositorio; ver `implementacion/configuraciones/.env.example`):

```ini
# Backend Java
SERVER_BIND_ADDRESS=127.0.0.1
SERVER_PORT=9080
APP_STORAGE_DIR=C:\SeveraSOI\storage
AI_ENGINE_URL=http://<TAILSCALE_IP_MATTEOXPC>:9000
AI_FALLBACK_ENABLED=true
AI_FALLBACK_URL=http://127.0.0.1:9001
AI_CIRCUIT_FAILURE_THRESHOLD=2
AI_CIRCUIT_OPEN_DURATION_MS=30000
APP_ADMIN_USERNAME=<ADMIN_USER>
APP_ADMIN_PASSWORD=<STRONG_PASSWORD>

# Motor Python RAG
AI_ENGINE_HOST=127.0.0.1
AI_ENGINE_PORT=9001
LLM_PROVIDER=llama_server   # o groq / gemini / extractive en respaldo
LLAMA_SERVER_URL=http://127.0.0.1:5000
LLM_MODEL=Qwen2.5-14B-Instruct
DATA_DIR=C:\SeveraSOI\ai-fallback\data
```

### 2.3 Arranque y Operación de Servicios
- **Entorno local de desarrollo:** ejecutar `implementacion\scripts\start-local-dev.ps1` (o iniciar `uvicorn app.main:app` + `.\mvnw.cmd spring-boot:run`).
- **Servicios en VM Azure (`PARIGUANA-S01`):** gestionados mediante tareas programadas aisladas `SeveraSOI-AiFallback`, `SeveraSOI-Backend` y `SeveraSOI-DailyBackup` (diaria a las `02:00 AM`).
- **Nodo `MATTEOXPC`:** ejecutar según [GUIA_MATTEOXPC_OPCION_A.md](../../GUIA_MATTEOXPC_OPCION_A.md) (`C:\SeveraSOI-Node\start-severa-soi-node.ps1`).

---

## 3. Seguridad y Hardening

1. **Perímetro y Red (Tabla 8 U2):**
   - Solo el puerto **`443` (HTTPS)** está expuesto públicamente en IIS (`80` redirige `301` a HTTPS; cabeceras `X-Frame-Options`, `X-Content-Type-Options`, HSTS).
   - Java escucha exclusivamente en `127.0.0.1:9080`; el fallback Python en `127.0.0.1:9001`.
   - En `MATTEOXPC`, el puerto `9000` se abre en el Firewall de Windows **únicamente** para la IP Tailscale de la VM Azure (`FW-04`).
2. **Validación Documental (`ManageDocumentService`):**
   - Extensión `.pdf` obligatoria, tamaño máximo `35 MiB`, firma `%PDF-`, marcador `%%EOF`, bloqueo de acciones `/JavaScript`, `/JS` y `/Launch`, deduplicación por `SHA-256`, sanitización anti path-traversal y verificación de texto extraíble en `pypdf` (rechazo limpio con `HTTP 400` / `413`).
3. **MCP en Doble Capa (`QueryMcpToolService` + `LocalMcpServer`):**
   - Únicamente 5 herramientas permitidas: `getDocumentIndexStatus`, `getServiceStatus`, `getAcademicCalendar`, `getStudentSchedule`, `getStudentTramites`.
   - Cualquier herramienta fuera de lista o argumento inesperado es rechazada con `HTTP 403` (`UnauthorizedToolException`).

---

## 4. Respaldo, Restauración y Pruebas

- **Respaldo diario (`RNF-05`):**
  ```powershell
  powershell -NoProfile -ExecutionPolicy Bypass -File C:\SeveraSOI\scripts\backup-documents.ps1 `
    -SourceDir C:\SeveraSOI\storage -BackupRoot C:\SeveraSOI\backups -RetentionCount 7
  ```
  Genera copia completa con `robocopy` y manifiesto `backup-manifest.json` con hashes `SHA-256` por archivo. Verificado en producción (`FI-06`) sobre el respaldo automático `20261213-020002`: **43/43 archivos** restaurados y verificados en **`1.91 s`** con **`0` discrepancias SHA-256** frente al manifiesto y al almacenamiento vivo (`20/20` docs y `9,496` chunks sincronizados).
- **Verificación unitaria, integración y campo (`v1.9` — `39/41` PASA · 2 excepciones de VM compartida en `FW-05`/`FW-06`):**
  - Java: `$env:JAVA_HOME="C:\Program Files\Java\jdk-21.0.12.1"; .\mvnw.cmd clean test package` (**15/15**, `BUILD SUCCESS`).
  - Python: `.\.venv\Scripts\python.exe -m unittest discover -s tests -v` (**6/6**).
  - Gold Set (`Q01..Q20`) sobre GPU `MATTEOXPC` (`Qwen2.5-14B-Instruct`): **20/20** en `<= 60 s` (máx. **`9.9 s`**, mediana **`3.81 s`**); **19/20** automático + `Q05` validada manualmente con `DOC-20` (**20/20 reales**, `5/5` abstenciones en `Q16..Q20`, `0` alucinaciones).
  - Resiliencia Tailscale (`FI-02`): `tailscale down` conmutó a Groq (`Circuit OPEN` tras 2 fallos, `0%` caída) y `tailscale up` recuperó automáticamente `CLOSED` (`MATTEOXPC`) en **`26 s`** sin reiniciar Java.
  - Exposición externa (`FW-01..FW-04`): puerto `443` abierto con TLS Let's Encrypt; puertos `9080`, `9001`, `8000`, `445` y `5985` cerrados al exterior (`False`); `MATTEOXPC:9000` accesible solo desde Azure vía Tailscale.
  - Suite automatizada: `python implementacion\scripts\run-unit3-suite.py` y `implementacion\scripts\verify-production.ps1`.

---

## 5. Solución de Problemas Frecuentes

| Síntoma | Causa probable | Acción recomendada |
|---|---|---|
| `/api/chat/health` muestra `circuitState: "OPEN"` y `Respaldo API IA` | `MATTEOXPC` apagada o puerto `9000` cerrado | El respaldo Groq mantiene el servicio activo; al encender `MATTEOXPC:9000`, esperar `30 s` para la transición `HALF_OPEN -> CLOSED`. |
| Error `HTTP 400` al subir un PDF | Archivo corrupto, con `/JavaScript` o PDF escaneado sin capa de texto | Validar que el PDF tenga texto seleccionable y no supere `35 MiB`. |
| Error `HTTP 429` en proveedor cloud de respaldo | Ráfaga superior a `8,000 TPM` en Groq | El adaptador Python reintenta respetando `Retry-After`; espaciar pruebas automatizadas cada `7 s` o conectar nodo local `MATTEOXPC`. |
