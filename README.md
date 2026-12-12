# Chatbot RAG + MCP con ProjectSevera

**Universidad Privada de Tacna — Facultad de Ingeniería — Escuela Profesional de Ingeniería de Sistemas**  
**Curso:** Sistemas Operativos I  
**Docente:** Dr. Renzo Alberto Taco Coayla  
**Semestre Académico:** 2026-II  
**Despliegue en vivo (Azure + IIS + HTTPS):** https://asistente-upt.sytes.net

---

## Descripción del Proyecto

Aplicación web de asistencia académica y documental para consultar documentos oficiales y manuales técnicos en formato PDF mediante lenguaje natural, integrando **Retrieval-Augmented Generation (RAG)** con citas trazables por documento y página, abstención controlada ante evidencia insuficiente y **Model Context Protocol (MCP)** de solo lectura.

### Arquitectura Híbrida Distribuida (Puertos Aislados)
- **Nodo Azure (`PARIGUANA-S01`, Windows Server 2022 + IIS):**
  - Reverse Proxy HTTPS (`TCP 443`, Let's Encrypt) &rarr; `127.0.0.1:9080`.
  - Backend Java 21 + Spring Boot 3.4.5 (arquitectura hexagonal: `domain`, `application`, `infrastructure`).
  - Spring Security con cuentas en memoria protegidas con BCrypt (`estudiante` / `admin`), repositorio privado de PDFs + `metadata.json` atómico y servidor MCP local de solo lectura (`getDocumentIndexStatus`, `getServiceStatus`, `getAcademicCalendar`, `getStudentSchedule`, `getStudentTramites`).
- **Nodo IA (`MATTEOXPC`, Windows + FastAPI + ProjectSevera):**
  - Servicio Python FastAPI en puerto `9000` (accesible únicamente vía Tailscale VPN `100.90.5.42:9000` con `X-API-Key`).
  - Extracción PDF página por página (`pypdf`), chunking con solapamiento, índice vectorial persistente (`FAISS` / `NumPy`), y generación con LLM local (`llama-server` / proveedor configurable).

---

## Estructura Oficial del Repositorio

```text
FUENTE-SOI/
├── investigacion/
│   └── articulos/              # Artículos científicos de revisión bibliográfica
├── diseno/                     # Informe U2, diapositivas y artefactos de diseño
│   ├── arquitectura/
│   ├── diagramas/
│   ├── requerimientos/
│   └── plan_pruebas/
├── implementacion/
│   ├── codigo/
│   │   ├── backend-java/       # Spring Boot 3.4.5 + Java 21 (Hexagonal + Figma UI + MCP)
│   │   └── ai-engine-python/   # FastAPI + RAG + pypdf + índice vectorial (Puerto 9000/8000)
│   ├── scripts/                # Arranque local, backup SHA-256 RNF-05, SSH/Firewall Azure
│   ├── configuraciones/        # .env.example, IIS web.config
│   └── evidencias/
├── manuales/
│   ├── usuario/
│   └── tecnico/
├── presentacion/
├── docs/                       # Sitio web estático para GitHub Pages
├── index.html                  # Entrada actual de GitHub Pages
└── README.md
```

---

## Arranque y Pruebas Locales

1. **Motor IA Python (`implementacion/codigo/ai-engine-python`):**
   ```powershell
   python -m venv .venv
   .\.venv\Scripts\python.exe -m pip install -r requirements.txt
   .\.venv\Scripts\python.exe -m unittest discover -s tests -v
   ```
2. **Backend Java + MCP (`implementacion/codigo/backend-java`, JDK 21):**
   ```powershell
   $env:JAVA_HOME = "C:\Program Files\Java\jdk-21.0.12.1"
   .\mvnw.cmd test
   ```
3. **Ejecución conjunta en desarrollo local:**
   ```powershell
   powershell -ExecutionPolicy Bypass -File .\implementacion\scripts\start-local-dev.ps1
   ```
