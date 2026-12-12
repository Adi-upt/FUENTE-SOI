#Requires -RunAsAdministrator
<#
.SYNOPSIS
  Ejecuta los componentes como SERVICIOS persistentes de Windows (arrancan solos
  tras un reinicio y se reinician si fallan) usando NSSM (https://nssm.cc).

  MATTEO-01 : ProjectSevera-Backend  (java -jar backend.jar, escucha en 127.0.0.1:8080)
  MATTEOXPC : ProjectSevera-IA       (uvicorn FastAPI en la IP de Tailscale, puerto 8000)

.EJEMPLO
  .\03_servicios_windows.ps1 -Nodo MATTEO-01 -Jar C:\ProjectSevera\app\backend.jar
  .\03_servicios_windows.ps1 -Nodo MATTEOXPC -DirIA C:\ProjectSevera\ia

.NOTAS
  - Descargar nssm-2.24.zip de https://nssm.cc/download y copiar win64\nssm.exe a C:\Tools\nssm.exe
  - Los secretos (hash BCrypt del ADMIN, claves) se pasan como variables de entorno del
    servicio. En el repositorio solo deben aparecer como <PLACEHOLDER>.
#>
param(
    [Parameter(Mandatory)][ValidateSet("MATTEO-01", "MATTEOXPC")][string]$Nodo,
    [string]$Nssm    = "C:\Tools\nssm.exe",
    [string]$Java    = "C:\Program Files\Java\jdk-21\bin\java.exe",
    [string]$Jar     = "C:\ProjectSevera\app\backend.jar",
    [string]$DirIA   = "C:\ProjectSevera\ia",
    [string]$AppIA   = "main:app",
    [int]   $PuertoIA = 8000,
    [string]$Logs    = "C:\ProjectSevera\logs"
)
$ErrorActionPreference = "Stop"
if (-not (Test-Path $Nssm)) { throw "No se encontró NSSM en $Nssm" }
New-Item -ItemType Directory -Force -Path $Logs | Out-Null

function Instalar-Servicio($nombre, $exe, $argumentos, $dir, $descripcion) {
    if (Get-Service $nombre -ErrorAction SilentlyContinue) {
        & $Nssm stop $nombre | Out-Null; & $Nssm remove $nombre confirm | Out-Null
    }
    & $Nssm install $nombre $exe $argumentos
    & $Nssm set $nombre AppDirectory $dir
    & $Nssm set $nombre Description $descripcion
    & $Nssm set $nombre Start SERVICE_DELAYED_AUTO_START          # arranca tras la red/Tailscale
    & $Nssm set $nombre AppStdout "$Logs\$nombre.out.log"
    & $Nssm set $nombre AppStderr "$Logs\$nombre.err.log"
    & $Nssm set $nombre AppRotateFiles 1
    & $Nssm set $nombre AppRotateOnline 1
    & $Nssm set $nombre AppRotateBytes 10485760                   # rota cada 10 MB
    & $Nssm set $nombre AppExit Default Restart
    & $Nssm set $nombre AppRestartDelay 5000
    # Recuperación del Administrador de servicios: reiniciar a los 5 s, 10 s y 30 s
    sc.exe failure $nombre reset= 86400 actions= restart/5000/restart/10000/restart/30000 | Out-Null
}

if ($Nodo -eq "MATTEO-01") {
    Instalar-Servicio "ProjectSevera-Backend" $Java "-Xms256m -Xmx1g -jar `"$Jar`" --spring.profiles.active=prod" `
        (Split-Path $Jar) "Chatbot RAG+MCP - Backend Spring Boot (127.0.0.1:8080)"
    # Variables de entorno del servicio (reemplazar placeholders en el servidor, NUNCA en GitHub)
    & $Nssm set ProjectSevera-Backend AppEnvironmentExtra `
        "ADMIN_USERNAME=<ADMIN_USER>" "ADMIN_PASSWORD_BCRYPT=<HASH_BCRYPT>" "IA_BASE_URL=http://<IP_TAILSCALE_MATTEOXPC>:$PuertoIA"
    Set-Service W3SVC -StartupType Automatic
    Start-Service ProjectSevera-Backend
}

if ($Nodo -eq "MATTEOXPC") {
    $py = Join-Path $DirIA ".venv\Scripts\python.exe"
    if (-not (Test-Path $py)) { throw "No existe el entorno virtual: $py (python -m venv .venv)" }
    $tsip = (& tailscale ip -4) | Select-Object -First 1
    if (-not $tsip) { throw "Tailscale no tiene IP. Ejecutar 'tailscale up' primero." }
    Instalar-Servicio "ProjectSevera-IA" $py "-m uvicorn $AppIA --host $tsip --port $PuertoIA --workers 1" `
        $DirIA "Chatbot RAG+MCP - Motor IA FastAPI + ProjectSevera (solo Tailscale)"
    # Si el modelo/índice está en el perfil de un usuario, ejecutar el servicio con esa cuenta:
    #   & $Nssm set ProjectSevera-IA ObjectName ".\usuario" "<CONTRASENA>"
    Start-Service ProjectSevera-IA
}

Set-Service Tailscale -StartupType Automatic -ErrorAction SilentlyContinue
Get-Service ProjectSevera-*, Tailscale, W3SVC -ErrorAction SilentlyContinue | Format-Table Name, Status, StartType
Write-Host "Prueba PN-10: Restart-Computer y luego volver a ejecutar el Get-Service de arriba." -ForegroundColor Green
