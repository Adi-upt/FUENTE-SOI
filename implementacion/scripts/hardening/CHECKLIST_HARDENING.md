# Checklist de hardening SO/Red y respaldo — PARIGUANA-S01 (U3) / MATTEOXPC

> **Equivalencia de entorno U2 → U3:** En la puesta en producción se migró la VM Azure de `MATTEO-01` a `PARIGUANA-S01` usando directorio aislado `C:\SeveraSOI\`, backend en `127.0.0.1:9080`, respaldo IA en `127.0.0.1:9001`, sitio IIS `severa-soi` (`id=8`) y nodo GPU `MATTEOXPC` dedicado en puerto `9000` (en lugar de `8080`/`8000` para no afectar aplicaciones preexistentes en la VM).

Orden recomendado de aplicación. Marcar cada casilla y guardar captura/salida como evidencia en `implementacion/evidencias/`.
Todos los scripts: **PowerShell como Administrador** (`Set-ExecutionPolicy -Scope Process Bypass` si Windows bloquea la ejecución).

## 0. Antes de empezar
- [x] Instantánea/respaldo del entorno en Azure y aislamiento completo respecto a sitios previos (`wawawaw`).
- [x] Tailscale instalado y conectado en ambos nodos (`tailscale status` → ping `55 ms` a `matte0xpc`).
- [ ] RDP probado a la **IP de Tailscale** de `PARIGUANA-S01` antes de restringir puerto `3389`.
- [x] Carpeta de trabajo: `C:\SeveraSOI\{app,storage,ai-fallback,backups,logs,scripts}` y `metadata.json` en `storage\`.

## 1. PARIGUANA-S01 — IIS proxy inverso (`01_iis_reverse_proxy.ps1`)
- [x] IIS + URL Rewrite + ARR 3.0 instalados.
- [x] Proxy ARR habilitado y timeouts configurados.
- [x] Sitio `severa-soi` con HTTPS `443` (certificado Let's Encrypt vía `win-acme`) → `http://127.0.0.1:9080`, HTTP `80` → redirección HTTPS.
- [x] Cabeceras de seguridad configuradas y validación `HTML libre de CDN externo` (`verify-production.ps1`).
- [x] `maxAllowedContentLength=41943040` (`40 MB`) acorde al límite de `35 MiB` del backend.
- [ ] Desactivación global de TLS 1.0/1.1 a nivel servidor verificada fuera del sitio sin afectar servicios preexistentes.
- [x] Spring Boot ligado exclusivamente a `127.0.0.1:9080` con `forward-headers-strategy: native`.

## 2. Firewall (`02_firewall_nsg_tailscale.ps1` + Azure CLI + `tailscale-acl.hujson`)
Reglas según el **Informe de Unidad II, Tabla 8**:

| Regla | Origen → destino | Acción (U2) | Dónde se aplica | Hecho |
|---|---|---|---|---|
| FW-01 | Internet → IIS Azure TCP 443 | Permitir | NSG + Windows Firewall `PARIGUANA-S01` (`https://asistente-upt.sytes.net` HTTP 200) | [x] |
| FW-02 | Internet → Spring Boot 9080 / 8080 / MCP | No publicar / denegar | Verificado externo con `Test-NetConnection 9080 -> False` | [x] |
| FW-03 | Internet → FastAPI PC TCP 9000 / VM 9001 | No publicar / denegar | Verificado en escaneo externo (`9001 -> False`; ligado exclusivamente a `127.0.0.1:9001`) | [x] |
| FW-04 | Tailscale Azure → API PC TCP 9000 | Permitir solo equipo autorizado | Regla `SeveraSOI-RAG-9000-AzureOnly` en `MATTEOXPC:9000` verificada en vivo desde `PARIGUANA-S01` (`HTTP 200`, 20 PDFs / 9,496 chunks) | [x] |
| FW-05 | Administrador autorizado → RDP Azure 3389 | Restringir por VPN o IP autorizada | **NO CUMPLE (Excepción VM compartida):** abierto en NSG por administración de `PARIGUANA-S01` | [ ] |
| FW-06 | Cualquier otro origen → servicios internos | Denegar entrada por defecto | **NO CUMPLE (Excepción VM compartida):** `445`, `5985`, `8000`, `8080`, `9001`, `9080` cerrados (`False`); SSH `22` abierto en NSG por otros proyectos en la VM | [ ] |

## 3. Servicios persistentes
- [x] Tareas programadas aisladas de ejecución continua: `SeveraSOI-Backend` (`127.0.0.1:9080`) y `SeveraSOI-AiFallback` (`127.0.0.1:9001`) con logs en `C:\SeveraSOI\logs\`.
- [x] Nodo `ProjectSevera-IA` (`C:\SeveraSOI-Node`) levantado en `MATTEOXPC:9000` (`Qwen2.5-14B-Instruct`, 20 PDFs / 9,496 fragmentos, Circuit Breaker `CLOSED`).
- [x] `W3SVC` y `Tailscale` activos.
- [x] Secretos aislados en `.env` con permisos restringidos (`SYSTEM` + `Administrators`), excluidos de Git.

## 4. Respaldo y restauración (`backup-documents.ps1` / `04_backup.ps1` / `05_restore.ps1`)
- [x] Tarea diaria `SeveraSOI-DailyBackup` programada a las `02:00 AM` (`RetentionCount=7`).
- [x] Manifiesto SHA-256 por archivo generado y verificado en vivo: **33 archivos** respaldados en **`2.03 s`** (`0` discrepancias SHA-256).
- [x] `FI-06`: restauración controlada verificada sobre respaldo `20261213-020002` en **`1.91 s`** (`43/43` archivos, `0` discrepancias SHA-256 frente a manifiesto y `storage\`, `20/20` docs y `9,496` chunks sincronizados).

## 5. Evidencia final
- [x] `verify-production.ps1` ejecutado (100% OK) y `RESUMEN_EVIDENCIAS_U3.md` sanitizado actualizado a `v1.9` en `implementacion/evidencias/`.
- [x] Evidencias de enlace directo `MATTEOXPC:9000` (`FW-04`), prueba `FI-02` (`tailscale down/up` → failover Groq `OPEN` + retorno automático `CLOSED` en `26 s`) y Gold Set `Q01..Q20` en `Qwen2.5-14B` (`20/20` reales, `0` alucinaciones) verificadas en producción.
- [x] Sanitización garantizada: sin IPs privadas/cookies ni claves API en GitHub.
