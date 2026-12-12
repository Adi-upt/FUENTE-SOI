<#
.SYNOPSIS
    Habilita OpenSSH Server (solo autenticación por llave pública) y aplica reglas base de Windows Firewall
    en la VM Azure Windows Server 2022 (FW-01, FW-02, FW-05).
.NOTES
    Ejecutar en PowerShell como Administrador dentro de la VM de Azure.
#>
param(
    [Parameter(Mandatory = $false)]
    [string]$AuthorizedPublicKey = ''
)

$ErrorActionPreference = 'Stop'

Write-Host '[1/3] Verificando e instalando OpenSSH Server...' -ForegroundColor Cyan
$cap = Get-WindowsCapability -Online | Where-Object Name -like 'OpenSSH.Server*'
if ($cap.State -ne 'Installed') {
    Add-WindowsCapability -Online -Name OpenSSH.Server~~~~0.0.1.0 | Out-Null
}
Start-Service sshd
Set-Service -Name sshd -StartupType 'Automatic'

if ($AuthorizedPublicKey) {
    Write-Host '[2/3] Registrando llave pública SSH de administrador...' -ForegroundColor Cyan
    $adminKeys = 'C:\ProgramData\ssh\administrators_authorized_keys'
    New-Item -ItemType Directory -Path 'C:\ProgramData\ssh' -Force | Out-Null
    Add-Content -Path $adminKeys -Value $AuthorizedPublicKey.Trim() -Encoding UTF8
    icacls.exe $adminKeys /inheritance:r /grant 'Administrators:F' /grant 'SYSTEM:F' | Out-Null

    $sshdConfig = 'C:\ProgramData\ssh\sshd_config'
    $cfg = Get-Content $sshdConfig -Raw
    $cfg = $cfg -replace '#?PasswordAuthentication\s+yes', 'PasswordAuthentication no'
    $cfg = $cfg -replace '#?PubkeyAuthentication\s+yes', 'PubkeyAuthentication yes'
    Set-Content -Path $sshdConfig -Value $cfg -Encoding UTF8
    Restart-Service sshd
} else {
    Write-Host '[2/3] Saltando registro de llave (pasar -AuthorizedPublicKey "<ssh-ed25519 ...>").' -ForegroundColor Yellow
}

Write-Host '[3/3] Aplicando reglas de Windows Firewall (FW-01 HTTPS 443, bloqueo 8080 externo)...' -ForegroundColor Cyan
if (-not (Get-NetFirewallRule -DisplayName 'SOI-Allow-IIS-HTTPS-443' -ErrorAction SilentlyContinue)) {
    New-NetFirewallRule -DisplayName 'SOI-Allow-IIS-HTTPS-443' -Direction Inbound -Protocol TCP -LocalPort 443 -Action Allow | Out-Null
}
if (-not (Get-NetFirewallRule -DisplayName 'SOI-Block-External-Spring-8080' -ErrorAction SilentlyContinue)) {
    New-NetFirewallRule -DisplayName 'SOI-Block-External-Spring-8080' -Direction Inbound -Protocol TCP -LocalPort 8080 -RemoteAddress Any -Action Block | Out-Null
}

Write-Host 'Configuración base completada. Recuerda restringir SSH (22) y RDP (3389) en Azure NSG a tu IP o Tailscale.' -ForegroundColor Green
