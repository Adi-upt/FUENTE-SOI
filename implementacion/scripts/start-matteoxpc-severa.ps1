<#
.SYNOPSIS
    Arranca el motor ProjectSevera RAG (Sistemas Operativos I) en MATTEOXPC en puerto 9000,
    completamente aislado de SISVET (5055) y de los modelos llama-server existentes.
.PARAMETER BindIp
    IP privada de Tailscale en MATTEOXPC (por defecto 100.90.5.42).
.PARAMETER Port
    Puerto exclusivo para ProjectSevera SO I (por defecto 9000).
.PARAMETER LlmProvider
    Proveedor LLM: llama_server (producción local en MATTEOXPC), extractive, gemini o groq.
.PARAMETER ConfigureFirewall
    Si se ejecuta como Administrador, crea regla FW-04 permitiendo TCP 9000 solo desde Azure (100.126.49.88).
#>
param(
    [string]$BindIp = '100.90.5.42',
    [int]$Port = 9000,
    [string]$LlmProvider = 'llama_server',
    [string]$LlamaServerUrl = 'http://127.0.0.1:5000',
    [string]$DataDir = 'C:\SeveraSOI-AI\data',
    [switch]$ConfigureFirewall
)

$ErrorActionPreference = 'Stop'

$scriptDir = Split-Path -Parent $MyInvocation.MyCommand.Path
$pyDir = Resolve-Path (Join-Path $scriptDir '..\codigo\ai-engine-python')
$venvPy = Join-Path $pyDir '.venv\Scripts\python.exe'

if (-not (Test-Path $venvPy)) {
    Write-Host '[1/3] Creando .venv aislado para ProjectSevera SO I...' -ForegroundColor Cyan
    Push-Location $pyDir
    python -m venv .venv
    & $venvPy -m pip install --upgrade pip
    & $venvPy -m pip install -r requirements.txt
    Pop-Location
}

if ($ConfigureFirewall) {
    Write-Host '[2/3] Configurando regla Firewall FW-04 (solo Azure Tailscale 100.126.49.88 -> 9000)...' -ForegroundColor Cyan
    $ruleName = 'SOI-Allow-Azure-To-Severa-9000'
    if (-not (Get-NetFirewallRule -DisplayName $ruleName -ErrorAction SilentlyContinue)) {
        New-NetFirewallRule -DisplayName $ruleName -Direction Inbound -Protocol TCP -LocalPort $Port -RemoteAddress '100.126.49.88' -Action Allow | Out-Null
    }
}

New-Item -ItemType Directory -Path $DataDir -Force | Out-Null
$env:AI_ENGINE_HOST = $BindIp
$env:AI_ENGINE_PORT = "$Port"
$env:DATA_DIR = $DataDir
$env:LLM_PROVIDER = $LlmProvider
$env:LLAMA_SERVER_URL = $LlamaServerUrl

Write-Host "[3/3] Iniciando ProjectSevera RAG en http://${BindIp}:${Port} (LLM_PROVIDER=$LlmProvider)..." -ForegroundColor Green
Push-Location $pyDir
try {
    & $venvPy -m uvicorn app.main:app --host $BindIp --port $Port
} finally {
    Pop-Location
}
