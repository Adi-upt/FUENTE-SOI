#Requires -RunAsAdministrator
<#
.SYNOPSIS
  MATTEO-01 (Windows Server 2022): IIS + URL Rewrite + ARR como proxy inverso
  HTTPS 443 -> http://127.0.0.1:8080 (Spring Boot). Incluye redirección HTTP->HTTPS,
  cabeceras de seguridad, límite de carga, desactivación de TLS 1.0/1.1 y control de
  tasa de consultas públicas (control E-04 del Informe de Unidad II).

.EJEMPLO
  .\01_iis_reverse_proxy.ps1 -HostName "chat.midominio.com" -MaxUploadMB 50
  .\01_iis_reverse_proxy.ps1                       # laboratorio: certificado autofirmado

.NOTAS
  - Ejecutar en PowerShell como Administrador.
  - En Spring Boot (application.properties) configurar:
        server.address=127.0.0.1
        server.port=8080
        server.forward-headers-strategy=framework
        spring.servlet.multipart.max-file-size=50MB
        spring.servlet.multipart.max-request-size=50MB
  - Para certificado público gratuito (Let's Encrypt) en IIS se puede usar win-acme
    y luego pasar su huella con -CertThumbprint.
#>
param(
    [string]$SiteName       = "ProjectSevera",
    [string]$HostName       = "",
    [string]$SitePath       = "C:\inetpub\projectsevera",
    [int]   $BackendPort    = 8080,
    [int]   $MaxUploadMB    = 50,
    [int]   $MaxPeticiones  = 30,     # E-04: peticiones máximas por IP...
    [int]   $VentanaMs      = 10000,  # ...en esta ventana (10 s). Ajustar tras PN-06.
    [string]$CertThumbprint = ""
)
$ErrorActionPreference = "Stop"
function Paso($t) { Write-Host "`n=== $t ===" -ForegroundColor Cyan }

# ---------------------------------------------------------------- 1. IIS
Paso "1. Instalando rol IIS"
Install-WindowsFeature -Name Web-Server, Web-Mgmt-Console, Web-Http-Redirect, `
    Web-Filtering, Web-Http-Logging, Web-Request-Monitor, Web-IP-Security -IncludeManagementTools | Out-Null

# ---------------------------------------------------------------- 2. URL Rewrite + ARR
Paso "2. Instalando URL Rewrite 2.1 y Application Request Routing 3.0"
# El orden importa: ARR depende de URL Rewrite. Verificar que los enlaces sigan vigentes
# en https://www.iis.net/downloads/microsoft/url-rewrite y .../application-request-routing
$modulos = [ordered]@{
    "rewrite_amd64_en-US.msi" = "https://download.microsoft.com/download/1/2/8/128E2E22-C1B9-44A4-BE2A-5859ED1D4592/rewrite_amd64_en-US.msi"
    "requestRouter_amd64.msi" = "https://download.microsoft.com/download/E/9/8/E9849D6A-020E-47E4-9FD0-A023E99B54EB/requestRouter_amd64.msi"
}
$tmp = Join-Path $env:TEMP "iis-modulos"
New-Item -ItemType Directory -Force -Path $tmp | Out-Null
[Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12
foreach ($m in $modulos.GetEnumerator()) {
    $msi = Join-Path $tmp $m.Key
    if (-not (Test-Path $msi)) { Invoke-WebRequest -Uri $m.Value -OutFile $msi -UseBasicParsing }
    $p = Start-Process msiexec.exe -ArgumentList "/i `"$msi`" /qn /norestart" -Wait -PassThru
    if ($p.ExitCode -notin 0, 1638, 3010) { throw "Fallo instalando $($m.Key) (codigo $($p.ExitCode))" }
}
Import-Module WebAdministration

# ---------------------------------------------------------------- 3. Activar proxy ARR
Paso "3. Activando proxy ARR a nivel de servidor"
$apphost = "MACHINE/WEBROOT/APPHOST"
Set-WebConfigurationProperty -PSPath $apphost -Filter "system.webServer/proxy" -Name "enabled"            -Value "True"
Set-WebConfigurationProperty -PSPath $apphost -Filter "system.webServer/proxy" -Name "preserveHostHeader" -Value "True"
Set-WebConfigurationProperty -PSPath $apphost -Filter "system.webServer/proxy" -Name "timeout"            -Value "00:02:00"  # RAG <= 60 s + margen
Set-WebConfigurationProperty -PSPath $apphost -Filter "system.webServer/proxy" -Name "reverseRewriteHostInResponseHeaders" -Value "False"
# Permitir que la regla escriba X-Forwarded-Proto
$vars = Get-WebConfigurationProperty -PSPath $apphost -Filter "system.webServer/rewrite/allowedServerVariables" -Name "Collection"
if (-not ($vars | Where-Object { $_.name -eq "HTTP_X_FORWARDED_PROTO" })) {
    Add-WebConfigurationProperty -PSPath $apphost -Filter "system.webServer/rewrite/allowedServerVariables" -Name "." -Value @{ name = "HTTP_X_FORWARDED_PROTO" }
}
# Ocultar versión de IIS/ASP.NET a nivel servidor
Set-WebConfigurationProperty -PSPath $apphost -Filter "system.webServer/security/requestFiltering" -Name "removeServerHeader" -Value "True"

# ---------------------------------------------------------------- 4. Sitio + web.config
Paso "4. Creando sitio $SiteName"
New-Item -ItemType Directory -Force -Path $SitePath | Out-Null
$maxBytes = $MaxUploadMB * 1MB
@"
<?xml version="1.0" encoding="UTF-8"?>
<configuration>
  <system.webServer>
    <rewrite>
      <rules>
        <rule name="HTTP a HTTPS" stopProcessing="true">
          <match url="(.*)" />
          <conditions><add input="{HTTPS}" pattern="off" ignoreCase="true" /></conditions>
          <action type="Redirect" url="https://{HTTP_HOST}/{R:1}" redirectType="Permanent" />
        </rule>
        <rule name="Proxy a Spring Boot" stopProcessing="true">
          <match url="(.*)" />
          <serverVariables><set name="HTTP_X_FORWARDED_PROTO" value="https" /></serverVariables>
          <action type="Rewrite" url="http://127.0.0.1:$BackendPort/{R:1}" />
        </rule>
      </rules>
    </rewrite>
    <security>
      <requestFiltering removeServerHeader="true">
        <requestLimits maxAllowedContentLength="$maxBytes" />
      </requestFiltering>
    </security>
    <httpProtocol>
      <customHeaders>
        <remove name="X-Powered-By" />
        <add name="Strict-Transport-Security" value="max-age=31536000" />
        <add name="X-Content-Type-Options" value="nosniff" />
        <add name="X-Frame-Options" value="DENY" />
        <add name="Referrer-Policy" value="no-referrer" />
      </customHeaders>
    </httpProtocol>
  </system.webServer>
</configuration>
"@ | Set-Content -Path (Join-Path $SitePath "web.config") -Encoding UTF8

if (Get-Website -Name "Default Web Site" -ErrorAction SilentlyContinue) { Stop-Website -Name "Default Web Site" }
if (-not (Get-Website -Name $SiteName -ErrorAction SilentlyContinue)) {
    New-Website -Name $SiteName -PhysicalPath $SitePath -Port 80 -HostHeader $HostName | Out-Null
}

# ---------------------------------------------------------------- 5. HTTPS
Paso "5. Configurando enlace HTTPS 443"
if (-not $CertThumbprint) {
    $dns = if ($HostName) { $HostName } else { $env:COMPUTERNAME }
    Write-Warning "Sin -CertThumbprint: se crea certificado AUTOFIRMADO para '$dns' (solo laboratorio)."
    $cert = New-SelfSignedCertificate -DnsName $dns -CertStoreLocation "Cert:\LocalMachine\My" -NotAfter (Get-Date).AddYears(1)
    $CertThumbprint = $cert.Thumbprint
}
$sni = if ($HostName) { 1 } else { 0 }
if (-not (Get-WebBinding -Name $SiteName -Protocol https -ErrorAction SilentlyContinue)) {
    New-WebBinding -Name $SiteName -Protocol https -Port 443 -HostHeader $HostName -SslFlags $sni
}
(Get-WebBinding -Name $SiteName -Protocol https).AddSslCertificate($CertThumbprint, "My")

# ---------------------------------------------------------------- 5b. Control de tasa (E-04)
Paso "5b. Control de tasa de consultas públicas (Dynamic IP Restrictions)"
$dip = "system.webServer/security/dynamicIpSecurity"
Set-WebConfigurationProperty -PSPath $apphost -Filter $dip -Name "denyAction" -Value "AbortRequest"
Set-WebConfigurationProperty -PSPath $apphost -Filter "$dip/denyByRequestRate" -Name "enabled" -Value "True"
Set-WebConfigurationProperty -PSPath $apphost -Filter "$dip/denyByRequestRate" -Name "maxRequests" -Value $MaxPeticiones
Set-WebConfigurationProperty -PSPath $apphost -Filter "$dip/denyByRequestRate" -Name "requestIntervalInMilliseconds" -Value $VentanaMs
Set-WebConfigurationProperty -PSPath $apphost -Filter "$dip/denyByConcurrentRequests" -Name "enabled" -Value "True"
Set-WebConfigurationProperty -PSPath $apphost -Filter "$dip/denyByConcurrentRequests" -Name "maxConcurrentRequests" -Value 10
Write-Host "Más de $MaxPeticiones peticiones en $($VentanaMs/1000) s desde una misma IP se cortan."

# ---------------------------------------------------------------- 6. TLS
Paso "6. Desactivando SSL 3.0, TLS 1.0 y TLS 1.1 (requiere reinicio)"
$base = "HKLM:\SYSTEM\CurrentControlSet\Control\SecurityProviders\SCHANNEL\Protocols"
foreach ($proto in "SSL 3.0", "TLS 1.0", "TLS 1.1") {
    foreach ($lado in "Server", "Client") {
        $k = "$base\$proto\$lado"
        New-Item -Path $k -Force | Out-Null
        New-ItemProperty -Path $k -Name "Enabled"           -Value 0 -PropertyType DWord -Force | Out-Null
        New-ItemProperty -Path $k -Name "DisabledByDefault" -Value 1 -PropertyType DWord -Force | Out-Null
    }
}
foreach ($proto in "TLS 1.2") {
    $k = "$base\$proto\Server"; New-Item -Path $k -Force | Out-Null
    New-ItemProperty -Path $k -Name "Enabled" -Value 1 -PropertyType DWord -Force | Out-Null
    New-ItemProperty -Path $k -Name "DisabledByDefault" -Value 0 -PropertyType DWord -Force | Out-Null
}

# ---------------------------------------------------------------- 7. Verificación
Paso "7. Verificación"
iisreset /restart | Out-Null
Get-WebBinding -Name $SiteName | Format-Table protocol, bindingInformation
$escucha = Get-NetTCPConnection -LocalPort $BackendPort -State Listen -ErrorAction SilentlyContinue
if ($escucha) {
    $escucha | Format-Table LocalAddress, LocalPort, OwningProcess
    if ($escucha.LocalAddress -contains "0.0.0.0" -or $escucha.LocalAddress -contains "::") {
        Write-Warning "Spring Boot escucha en todas las interfaces. Configurar server.address=127.0.0.1"
    }
} else { Write-Warning "Nada escucha en $BackendPort todavía (backend apagado). Verificar luego." }
Write-Host "Pruebas manuales:"
Write-Host "  curl.exe -I  http://localhost        -> 301 hacia https"
Write-Host "  curl.exe -kI https://localhost       -> 200/302 desde Spring Boot + cabecera Strict-Transport-Security"
Write-Host "Reinicie el servidor para aplicar los cambios de TLS: Restart-Computer" -ForegroundColor Yellow
