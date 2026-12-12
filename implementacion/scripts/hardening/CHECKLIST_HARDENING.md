# Checklist de hardening SO/Red y respaldo — MATTEO-01 y MATTEOXPC

Orden recomendado de aplicación. Marcar cada casilla y guardar captura/salida como evidencia en `implementacion/evidencias/`.
Todos los scripts: **PowerShell como Administrador** (`Set-ExecutionPolicy -Scope Process Bypass` si Windows bloquea la ejecución).

## 0. Antes de empezar
- [ ] Instantánea (snapshot) del disco de MATTEO-01 en Azure (punto de retorno).
- [ ] Tailscale instalado y conectado en ambos nodos (`tailscale status`).
- [ ] RDP probado a la **IP de Tailscale** de MATTEO-01 (`tailscale ip -4`) — esto evita perder acceso en el paso 2.
- [ ] Carpeta de trabajo: `C:\ProjectSevera\{app,data\pdfs,logs,scripts}` y `metadata.json` en `data\`.

## 1. MATTEO-01 — IIS proxy inverso (`01_iis_reverse_proxy.ps1`)
- [ ] IIS + URL Rewrite + ARR instalados.
- [ ] Proxy ARR habilitado, `preserveHostHeader` activo, timeout 2 min.
- [ ] Sitio con HTTPS 443 → `http://127.0.0.1:8080`, HTTP 80 → 301 a HTTPS.
- [ ] Cabeceras: HSTS, `X-Content-Type-Options`, `X-Frame-Options`, sin `X-Powered-By` ni `Server`.
- [ ] `maxAllowedContentLength` igual al límite de carga del backend.
- [ ] TLS 1.0/1.1 y SSL 3.0 desactivados → reiniciar.
- [ ] Control de tasa de consultas públicas activo (Dynamic IP Restrictions; control **E-04** del Informe U2).
- [ ] Spring Boot con `server.address=127.0.0.1` y `server.forward-headers-strategy=framework`.

## 2. Firewall (`02_firewall_nsg_tailscale.ps1` + Azure CLI + `tailscale-acl.hujson`)
Reglas exactamente como en el **Informe de Unidad II, Tabla 8**:

| Regla | Origen → destino | Acción (U2) | Dónde se aplica | Hecho |
|---|---|---|---|---|
| FW-01 | Internet → IIS Azure TCP 443 | Permitir | NSG + Windows Firewall MATTEO-01 (80 solo para redirigir) | [ ] |
| FW-02 | Internet → Spring Boot 8080 / MCP | No publicar / denegar | NSG + Windows Firewall; Spring en 127.0.0.1; MCP por transporte local | [ ] |
| FW-03 | Internet → FastAPI PC TCP 8000 | No publicar / denegar | Firewall local MATTEOXPC; desactivar reglas amplias de python.exe | [ ] |
| FW-04 | Tailscale Azure → API PC TCP 8000 | Permitir solo equipo autorizado | Firewall local MATTEOXPC (interfaz Tailscale) + ACL `tag:web → tag:ia:8000` | [ ] |
| FW-05 | Administrador autorizado → RDP Azure 3389 | Restringir por VPN o IP autorizada | NSG + Windows Firewall, con tarea de reversión anti-bloqueo | [ ] |
| FW-06 | Cualquier otro origen → servicios internos | Denegar entrada por defecto | Ambos nodos; **comprobar con pruebas de conectividad** (matriz, sección 3.3) | [ ] |

Procedimiento seguro para restringir RDP **sin perder acceso**:
1. El script crea la tarea `FW-Revertir-RDP`, que reabre RDP en 15 min.
2. Abrir **otra** sesión RDP por la IP de Tailscale. Si funciona → `Unregister-ScheduledTask -TaskName FW-Revertir-RDP -Confirm:$false`.
3. Si no funciona, esperar 15 min; o desde Azure: `az vm run-command invoke ... RunPowerShellScript` (comando en el script).
4. Cuando todo esté probado, eliminar la regla NSG `FW-05-RDP-Admin` (RDP solo por Tailscale), como indica el Informe U2: verificar la VPN antes de cerrar la regla temporal.

## 3. Servicios persistentes (`03_servicios_windows.ps1`)
- [ ] NSSM en `C:\Tools\nssm.exe`.
- [ ] `ProjectSevera-Backend` (MATTEO-01): inicio automático retrasado, reinicio ante fallo, logs rotados.
- [ ] `ProjectSevera-IA` (MATTEOXPC): uvicorn ligado a la IP de Tailscale.
- [ ] `W3SVC` y `Tailscale` en automático.
- [ ] Secretos solo como variables de entorno del servicio (en GitHub: `<PLACEHOLDER>`).
- [ ] PN-10: `Restart-Computer` → todos en `Running`.

## 4. Respaldo y restauración (`04_backup.ps1`, `05_restore.ps1`, `06_tarea_backup_diario.ps1`)
- [ ] Copia en **destino externo** con `-CopiaRemota` (control **E-05** del Informe U2), además del disco de datos. Nunca la unidad D: temporal de Azure.
- [ ] Tarea diaria 02:00 como SYSTEM; `LastTaskResult = 0`.
- [ ] Manifiesto SHA-256 por archivo + hash del ZIP.
- [ ] Retención de 7 copias comprobada (ejecutar 8 veces en prueba y ver que quedan 7).
- [ ] `05_restore.ps1 -SoloVerificar` OK.
- [ ] PN-05: borrar un PDF de prueba → `05_restore.ps1` → integridad (SHA-256) y RTO anotados en `results.csv`.
- [ ] FI-06: tras restaurar, metadata.json y el índice (`getDocumentIndexStatus`) coinciden.

## 5. Evidencia final
- [ ] `07_verificar_hardening.ps1 -Nodo MATTEO-01 | Tee-Object evidencia_MATTEO-01.txt`
- [ ] `07_verificar_hardening.ps1 -Nodo MATTEOXPC | Tee-Object evidencia_MATTEOXPC.txt`
- [ ] Pruebas de conectividad FW-01..FW-06 de la matriz (sección 3.3), anotadas en `results.csv`.
- [ ] Antes de publicar capturas: **tapar IPs públicas, IPs de Tailscale, dominios internos y hashes**.
