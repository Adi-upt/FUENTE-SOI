<#
.SYNOPSIS
    Verifica todos los endpoints públicos, seguridad, Bootstrap autoalojado y bloqueo de puertos internos en producción.
#>
param(
    [string]$BaseUrl = 'https://asistente-upt.sytes.net',
    [string]$VmPublicIp = '68.211.176.162'
)

$ErrorActionPreference = 'Stop'
$failures = 0

function Check-Endpoint {
    param([string]$Path, [int]$ExpectedStatus, [string]$Method = 'GET', [string]$Body = '')
    $url = "$BaseUrl$Path"
    try {
        if ($Method -eq 'POST') {
            $resp = Invoke-WebRequest -Uri $url -Method Post -ContentType 'application/json' -Body $Body -UseBasicParsing -TimeoutSec 10
        } else {
            $resp = Invoke-WebRequest -Uri $url -Method Get -UseBasicParsing -TimeoutSec 10
        }
        $code = [int]$resp.StatusCode
        $content = $resp.Content
    } catch [System.Net.WebException] {
        $respObj = $_.Exception.Response
        if ($null -eq $respObj) { throw }
        $code = [int]$respObj.StatusCode
        $content = ''
    }

    if ($code -eq $ExpectedStatus) {
        Write-Host "[OK] $Method $Path -> HTTP $code" -ForegroundColor Green
    } else {
        Write-Host "[FAIL] $Method $Path -> HTTP $code (esperado $ExpectedStatus)" -ForegroundColor Red
        $script:failures++
    }
    return $content
}

$homeHtml = Check-Endpoint -Path '/' -ExpectedStatus 200
if ($homeHtml -match 'jsdelivr') {
    Write-Host '[FAIL] Todavía existe referencia a CDN jsdelivr en HTML' -ForegroundColor Red
    $failures++
} else {
    Write-Host '[OK] HTML libre de CDN externo (Bootstrap autoalojado)' -ForegroundColor Green
}

Check-Endpoint -Path '/css/bootstrap.min.css' -ExpectedStatus 200 | Out-Null
Check-Endpoint -Path '/css/figma-theme.css' -ExpectedStatus 200 | Out-Null
Check-Endpoint -Path '/asistente' -ExpectedStatus 200 | Out-Null
Check-Endpoint -Path '/login' -ExpectedStatus 200 | Out-Null
Check-Endpoint -Path '/api/mcp/tools' -ExpectedStatus 200 | Out-Null
Check-Endpoint -Path '/api/admin/documents' -ExpectedStatus 401 | Out-Null
Check-Endpoint -Path '/api/mcp/call' -Method 'POST' -Body '{"toolName":"writeDummyRecord","arguments":{}}' -ExpectedStatus 403 | Out-Null

$port9080Open = Test-NetConnection -ComputerName $VmPublicIp -Port 9080 -InformationLevel Quiet -WarningAction SilentlyContinue
if (-not $port9080Open) {
    Write-Host '[OK] Puerto interno 9080 bloqueado desde Internet (FW-02)' -ForegroundColor Green
} else {
    Write-Host '[FAIL] Puerto interno 9080 accesible desde Internet' -ForegroundColor Red
    $failures++
}

if ($failures -gt 0) {
    throw "Verificación fallida con $failures errores."
}
Write-Host 'Todas las verificaciones de producción pasaron correctamente.' -ForegroundColor Cyan
