#Requires -RunAsAdministrator
<#
.SYNOPSIS
  Auditoría rápida del hardening para sacar EVIDENCIAS (capturas) de PN-02, PN-06,
  PN-08 y PN-10. Ejecutar en cada nodo y guardar la salida:
    .\07_verificar_hardening.ps1 -Nodo MATTEO-01 | Tee-Object evidencia_MATTEO-01.txt
#>
param([Parameter(Mandatory)][ValidateSet("MATTEO-01", "MATTEOXPC")][string]$Nodo)
function Check($nombre, [bool]$ok, $detalle = "") {
    $estado = if ($ok) { "[OK]   " } else { "[FALLA]" }
    $color  = if ($ok) { "Green" } else { "Red" }
    Write-Host "$estado $nombre $detalle" -ForegroundColor $color
}
Write-Host "Auditoría $Nodo  $(Get-Date)" -ForegroundColor Cyan

$perfiles = Get-NetFirewallProfile
Check "Firewall activo en los 3 perfiles" (-not ($perfiles | Where-Object { -not $_.Enabled }))
Check "Entrada bloqueada por defecto" (-not ($perfiles | Where-Object { $_.DefaultInboundAction -ne "Block" }))

$rdp = Get-NetFirewallPortFilter -Protocol TCP | Where-Object LocalPort -eq 3389 | Get-NetFirewallRule | Where-Object Enabled -eq "True"
$rdpRemoto = ($rdp | Get-NetFirewallAddressFilter).RemoteAddress
Check "RDP restringido (no 'Any')" (-not ($rdpRemoto -contains "Any")) "-> $($rdpRemoto -join ', ')"
Check "Tarea de reversión RDP ya eliminada" (-not (Get-ScheduledTask -TaskName "FW-Revertir-RDP" -ErrorAction SilentlyContinue))

$svc = Get-Service Tailscale -ErrorAction SilentlyContinue
Check "Tailscale en ejecución y automático" ($svc.Status -eq "Running" -and $svc.StartType -eq "Automatic")

if ($Nodo -eq "MATTEO-01") {
    $l8080 = Get-NetTCPConnection -LocalPort 8080 -State Listen -ErrorAction SilentlyContinue
    Check "Spring Boot escucha solo en loopback" ($l8080 -and -not ($l8080.LocalAddress | Where-Object { $_ -notin "127.0.0.1", "::1" })) "-> $($l8080.LocalAddress -join ', ')"
    Check "IIS escucha en 443" ([bool](Get-NetTCPConnection -LocalPort 443 -State Listen -ErrorAction SilentlyContinue))
    $tls10 = (Get-ItemProperty "HKLM:\SYSTEM\CurrentControlSet\Control\SecurityProviders\SCHANNEL\Protocols\TLS 1.0\Server" -ErrorAction SilentlyContinue).Enabled
    Check "TLS 1.0 desactivado" ($tls10 -eq 0)
    $b = Get-Service ProjectSevera-Backend -ErrorAction SilentlyContinue
    Check "Servicio backend Running/Auto" ($b.Status -eq "Running" -and $b.StartType -match "Automatic")
    Check "Tarea de backup diario registrada" ([bool](Get-ScheduledTask -TaskName "ProjectSevera-Backup-Diario" -ErrorAction SilentlyContinue))
    $r = curl.exe -s -o NUL -w "%{http_code}" http://localhost 2>$null
    Check "HTTP redirige a HTTPS (301)" ($r -eq "301") "-> $r"
    $h = curl.exe -skI https://localhost 2>$null
    Check "Cabecera HSTS presente" ([bool]($h | Select-String "Strict-Transport-Security"))
    Check "Sin cabecera X-Powered-By" (-not ($h | Select-String "X-Powered-By"))
}
if ($Nodo -eq "MATTEOXPC") {
    $l8000 = Get-NetTCPConnection -LocalPort 8000 -State Listen -ErrorAction SilentlyContinue
    Check "FastAPI escucha solo en IP Tailscale" ($l8000 -and ($l8000.LocalAddress | Where-Object { $_ -like "100.*" }) -and -not ($l8000.LocalAddress -contains "0.0.0.0")) "-> $($l8000.LocalAddress -join ', ')"
    $ia = Get-Service ProjectSevera-IA -ErrorAction SilentlyContinue
    Check "Servicio IA Running/Auto" ($ia.Status -eq "Running" -and $ia.StartType -match "Automatic")
}
Write-Host "`nPrueba externa (desde otro equipo fuera de Azure):"
Write-Host "  Test-NetConnection <IP_PUBLICA> -Port 443   -> True"
Write-Host "  Test-NetConnection <IP_PUBLICA> -Port 8080  -> False"
Write-Host "  Test-NetConnection <IP_PUBLICA> -Port 3389  -> False"
