#Requires -RunAsAdministrator
<#
.SYNOPSIS
  RNF-05 / PN-05 — Restauración verificable con medición de RTO.
  1) Verifica el hash del ZIP   2) Extrae y verifica cada archivo contra el manifiesto
  3) Detiene el backend, guarda los datos actuales, restaura, arranca y espera health check
  4) Registra el RTO (tiempo total hasta servicio operativo)

.EJEMPLO
  .\05_restore.ps1 -SoloVerificar             # prueba sin tocar producción
  .\05_restore.ps1                            # restaura el respaldo más reciente
  .\05_restore.ps1 -Zip C:\Backups\ProjectSevera\backup_20261212_020000.zip

.PROCEDIMIENTO PN-05
  1. .\04_backup.ps1
  2. Eliminar un PDF de prueba de C:\ProjectSevera\data\pdfs
  3. .\05_restore.ps1   -> anotar RTO y "Hashes OK" en results.csv
#>
param(
    [string]$Zip       = "",
    [string]$Respaldos = "C:\Backups\ProjectSevera",
    [string]$Datos     = "C:\ProjectSevera\data",
    [string]$Servicio  = "ProjectSevera-Backend",
    [string]$Health    = "http://127.0.0.1:8080/actuator/health",
    [switch]$SoloVerificar
)
$ErrorActionPreference = "Stop"
$reloj = [Diagnostics.Stopwatch]::StartNew()
$sello = Get-Date -Format "yyyyMMdd_HHmmss"
$log = Join-Path $Respaldos "logs\restore_$sello.log"
New-Item -ItemType Directory -Force -Path (Split-Path $log) | Out-Null
function Log($m) { $l = "{0:yyyy-MM-dd HH:mm:ss}  {1}" -f (Get-Date), $m; Add-Content $log $l; Write-Host $l }

try {
    if (-not $Zip) { $Zip = (Get-ChildItem $Respaldos -Filter "backup_*.zip" | Sort-Object Name -Descending | Select-Object -First 1).FullName }
    if (-not $Zip) { throw "No hay respaldos en $Respaldos" }
    Log "Respaldo elegido: $Zip"

    # 1. Hash del ZIP
    $esperado = (Get-Content "$Zip.sha256").Split(" ")[0]
    $real = (Get-FileHash $Zip -Algorithm SHA256).Hash
    if ($esperado -ne $real) { throw "Hash del ZIP no coincide (esperado $esperado, real $real)" }
    Log "Hash del ZIP OK"

    # 2. Extraer y verificar archivo por archivo
    $tmp = Join-Path $env:TEMP "ps_restore_$sello"
    Expand-Archive -Path $Zip -DestinationPath $tmp -Force
    $manifiesto = Import-Csv (Join-Path $tmp "manifest.sha256.csv")
    $malos = $manifiesto | Where-Object { (Get-FileHash (Join-Path $tmp $_.ruta) -Algorithm SHA256).Hash -ne $_.sha256 }
    if ($malos) { throw "Archivos corruptos: $($malos.ruta -join ', ')" }
    Log "Hashes OK: $($manifiesto.Count) archivos verificados"

    if ($SoloVerificar) {
        Remove-Item $tmp -Recurse -Force
        Log ("SOLO VERIFICACIÓN completada en {0:N1} s" -f $reloj.Elapsed.TotalSeconds); exit 0
    }

    # 3. Restaurar
    Stop-Service $Servicio -ErrorAction SilentlyContinue
    if (Test-Path $Datos) { Rename-Item $Datos "$Datos.prev_$sello"; Log "Datos actuales guardados en $Datos.prev_$sello" }
    New-Item -ItemType Directory -Force -Path $Datos | Out-Null
    Copy-Item (Join-Path $tmp "metadata.json") $Datos
    Copy-Item (Join-Path $tmp "pdfs") $Datos -Recurse
    Remove-Item $tmp -Recurse -Force
    Start-Service $Servicio -ErrorAction SilentlyContinue

    # 4. Esperar a que el servicio responda (máx. 5 min)
    $ok = $false
    for ($i = 0; $i -lt 60 -and -not $ok; $i++) {
        try { $ok = (Invoke-WebRequest $Health -UseBasicParsing -TimeoutSec 5).StatusCode -eq 200 } catch { Start-Sleep 5 }
    }
    $reloj.Stop()
    Log ("Servicio operativo: {0} | RTO = {1:N1} s" -f $ok, $reloj.Elapsed.TotalSeconds)
    if (-not $ok) { Log "ADVERTENCIA: health check no respondió. Revisar $Servicio"; exit 2 }
    exit 0
}
catch {
    Log "ERROR: $($_.Exception.Message)"
    exit 1
}
