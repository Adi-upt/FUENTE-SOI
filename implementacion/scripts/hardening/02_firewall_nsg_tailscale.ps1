#Requires -RunAsAdministrator
<#
.SYNOPSIS
  Reglas FW-01 a FW-06 tal como las define el Informe de Unidad II (Tabla 8),
  con respaldo automático para NO perder el acceso RDP. Las reglas de Azure NSG
  van en el bloque comentado al final y la política de Tailscale en tailscale-acl.hujson.

  ID     Origen                     Destino / servicio          Acción (U2)                       Dónde se aplica (U2)
  FW-01  Internet                   IIS Azure TCP 443           Permitir                          NSG + Windows Firewall MATTEO-01
  FW-02  Internet                   Spring Boot 8080 / MCP      No publicar / denegar             NSG + Windows Firewall MATTEO-01
  FW-03  Internet                   FastAPI PC TCP 8000         No publicar / denegar             Firewall local MATTEOXPC
  FW-04  Tailscale Azure            API PC TCP 8000             Permitir solo equipo autorizado   Firewall local MATTEOXPC + ACL Tailscale
  FW-05  Administrador autorizado   RDP Azure TCP 3389          Restringir por VPN o IP autorizada NSG + Windows Firewall MATTEO-01
  FW-06  Cualquier otro origen      Servicios internos          Denegar entrada por defecto       Ambos nodos (comprobar con pruebas de conectividad)

.EJEMPLO
  # En MATTEO-01 (primero conectarse por RDP a su IP de Tailscale para confirmar que funciona)
  .\02_firewall_nsg_tailscale.ps1 -Nodo MATTEO-01 -AdminIP 190.xxx.xxx.xxx
  # En MATTEOXPC
  .\02_firewall_nsg_tailscale.ps1 -Nodo MATTEOXPC -PuertoIA 8000
#>
param(
    [Parameter(Mandatory)][ValidateSet("MATTEO-01", "MATTEOXPC")][string]$Nodo,
    [string]$AdminIP = "",          # IP pública del administrador (opcional, transitoria)
    [int]$PuertoIA = 8000,
    [int]$MinutosRespaldo = 15      # si no confirmas, las reglas RDP se revierten solas
)
$ErrorActionPreference = "Stop"
$TAILNET = "100.64.0.0/10"          # rango CGNAT que usa Tailscale

# ---------------------------------------------------------------- FW-06 (ambos nodos)
Write-Host "FW-06: perfiles activos, entrada denegada por defecto y log de descartes" -ForegroundColor Cyan
Set-NetFirewallProfile -Profile Domain, Private, Public -Enabled True `
    -DefaultInboundAction Block -DefaultOutboundAction Allow `
    -LogBlocked True -LogMaxSizeKilobytes 16384 `
    -LogFileName "%systemroot%\system32\LogFiles\Firewall\pfirewall.log"

if ($Nodo -eq "MATTEO-01") {
    # ------------------------------------------------------------ Red de seguridad anti-bloqueo
    Write-Host "Creando tarea de respaldo: en $MinutosRespaldo min se restaura RDP abierto si no confirmas" -ForegroundColor Yellow
    $revertir = 'Get-NetFirewallPortFilter -Protocol TCP | Where-Object LocalPort -eq 3389 | Get-NetFirewallRule | Set-NetFirewallRule -RemoteAddress Any -Enabled True'
    $accion  = New-ScheduledTaskAction -Execute "powershell.exe" -Argument "-NoProfile -Command `"$revertir`""
    $disparo = New-ScheduledTaskTrigger -Once -At (Get-Date).AddMinutes($MinutosRespaldo)
    Register-ScheduledTask -TaskName "FW-Revertir-RDP" -Action $accion -Trigger $disparo `
        -User "SYSTEM" -RunLevel Highest -Force | Out-Null

    # ------------------------------------------------------------ FW-01
    New-NetFirewallRule -DisplayName "FW-01 HTTPS 443 entrante" -Direction Inbound -Protocol TCP -LocalPort 443 -Action Allow -Profile Any | Out-Null
    New-NetFirewallRule -DisplayName "FW-01b HTTP 80 (solo redireccion a HTTPS)" -Direction Inbound -Protocol TCP -LocalPort 80 -Action Allow -Profile Any | Out-Null

    # ------------------------------------------------------------ FW-05 (independiente del idioma de Windows)
    $remotos = @($TAILNET); if ($AdminIP) { $remotos += $AdminIP }
    $rdp = Get-NetFirewallPortFilter -Protocol TCP | Where-Object LocalPort -eq 3389 | Get-NetFirewallRule
    $rdp | Set-NetFirewallRule -RemoteAddress $remotos
    Write-Host "FW-05: RDP restringido a $($remotos -join ', ')"

    # ------------------------------------------------------------ FW-02 (Spring Boot 8080 y MCP no publicados)
    New-NetFirewallRule -DisplayName "FW-02 Denegar 8080 externo (Spring Boot)" -Direction Inbound -Protocol TCP -LocalPort 8080 -Action Block -Profile Any | Out-Null
    # El tráfico de IIS a 127.0.0.1:8080 es loopback y no se ve afectado.
    # El servidor MCP usa transporte local (sin puerto): no requiere regla de entrada.

    Write-Host "`nAHORA: abre una NUEVA sesión RDP a la IP de Tailscale de MATTEO-01 (tailscale ip -4)." -ForegroundColor Green
    Write-Host "Si entra bien, confirma ejecutando:   Unregister-ScheduledTask -TaskName FW-Revertir-RDP -Confirm:`$false" -ForegroundColor Green
    Write-Host "Si NO entras, espera $MinutosRespaldo minutos: la regla se revierte sola." -ForegroundColor Green
    Write-Host "Último recurso desde Azure: az vm run-command invoke -g <RG> -n MATTEO-01 --command-id RunPowerShellScript --scripts `"$revertir`""
}

if ($Nodo -eq "MATTEOXPC") {
    # ------------------------------------------------------------ FW-03 (FastAPI no publicado a Internet ni a la LAN)
    # Desactivar reglas 'Permitir' creadas automáticamente para python/uvicorn (al aceptar el aviso de Windows)
    Get-NetFirewallApplicationFilter | Where-Object { $_.Program -match "python|uvicorn" } |
        Get-NetFirewallRule | Where-Object { $_.Direction -eq "Inbound" -and $_.Action -eq "Allow" } |
        ForEach-Object { Write-Host "Desactivando regla amplia: $($_.DisplayName)"; $_ | Disable-NetFirewallRule }

    # ------------------------------------------------------------ FW-04 (solo el equipo autorizado por Tailscale)
    # La entrada por defecto ya está denegada (FW-06), así que FW-03 se cumple sin regla de bloqueo
    # (en Windows un bloqueo anularía este permiso). La ACL de Tailscale limita además el origen a tag:web.
    New-NetFirewallRule -DisplayName "FW-04 FastAPI 8000 solo por Tailscale" -Direction Inbound -Protocol TCP `
        -LocalPort $PuertoIA -RemoteAddress $TAILNET -InterfaceAlias "Tailscale" -Action Allow -Profile Any | Out-Null

    # FW-06: RDP de MATTEOXPC tampoco queda abierto: solo por Tailscale
    Get-NetFirewallPortFilter -Protocol TCP | Where-Object LocalPort -eq 3389 | Get-NetFirewallRule |
        Set-NetFirewallRule -RemoteAddress $TAILNET

    $tsip = (& tailscale ip -4) 2>$null
    Write-Host "`nFW-03/FW-04 aplicados. Arranca uvicorn ligado SOLO a la IP de Tailscale:" -ForegroundColor Green
    Write-Host "   python -m uvicorn main:app --host $tsip --port $PuertoIA"
}

Write-Host "`nReglas FW activas:" -ForegroundColor Cyan
Get-NetFirewallRule -DisplayName "FW-*" | Format-Table DisplayName, Enabled, Direction, Action

<# =====================================================================
   AZURE NSG de MATTEO-01 (ejecutar en Azure Cloud Shell o con Azure CLI)
   Reemplazar <RG> y <NSG>. Ver primero las reglas existentes:
     az network nsg rule list -g <RG> --nsg-name <NSG> -o table

   # FW-01: HTTPS/HTTP desde Internet
   az network nsg rule create -g <RG> --nsg-name <NSG> -n FW-01-Web --priority 100 `
     --direction Inbound --access Allow --protocol Tcp --source-address-prefixes Internet `
     --destination-port-ranges 443 80

   # FW-05: RDP solo desde la IP del administrador (TRANSITORIO hasta probar RDP por Tailscale)
   az network nsg rule create -g <RG> --nsg-name <NSG> -n FW-05-RDP-Admin --priority 110 `
     --direction Inbound --access Allow --protocol Tcp --source-address-prefixes <ADMIN_IP>/32 `
     --destination-port-ranges 3389

   # FW-02 + FW-05 + FW-06: denegar 8080, RDP y cualquier otro puerto al resto de Internet
   az network nsg rule create -g <RG> --nsg-name <NSG> -n FW-02-05-Deny-Internos --priority 120 `
     --direction Inbound --access Deny --protocol Tcp --source-address-prefixes '*' `
     --destination-port-ranges 3389 8080 22 445 5985 5986

   # Eliminar la regla RDP abierta que crea el portal (el nombre puede variar: RDP, default-allow-rdp)
   az network nsg rule delete -g <RG> --nsg-name <NSG> -n RDP

   Estado final recomendado: cuando el RDP por Tailscale esté probado, borrar FW-05-RDP-Admin.
   Como pide el Informe U2, antes de cerrar la regla temporal se verifica que la conexión por VPN funcione.
   El tráfico de Tailscale viaja cifrado por UDP saliente y NO necesita abrir 3389 en el NSG.
   ===================================================================== #>
