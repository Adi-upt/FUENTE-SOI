<#
.SYNOPSIS
    Arranca el entorno de desarrollo local completo (Python RAG :8000 + Java Spring Boot :8080).
#>
$ErrorActionPreference = 'Stop'

$scriptDir = Split-Path -Parent $MyInvocation.MyCommand.Path
$repoRoot = Resolve-Path (Join-Path $scriptDir '..\..')
$pythonDir = Join-Path $repoRoot 'implementacion\codigo\ai-engine-python'
$javaDir = Join-Path $repoRoot 'implementacion\codigo\backend-java'

$venvPython = Join-Path $pythonDir '.venv\Scripts\python.exe'
if (-not (Test-Path $venvPython)) {
    throw "No se encontró el entorno virtual en $venvPython. Crea .venv e instala requirements.txt primero."
}

if (-not $env:JAVA_HOME) {
    $jdk21 = 'C:\Program Files\Java\jdk-21.0.12.1'
    if (Test-Path $jdk21) {
        $env:JAVA_HOME = $jdk21
    }
}

Write-Host '[1/2] Iniciando motor Python ProjectSevera en http://127.0.0.1:8000 ...' -ForegroundColor Cyan
$pyProc = Start-Process -FilePath $venvPython `
    -ArgumentList '-m', 'uvicorn', 'app.main:app', '--host', '127.0.0.1', '--port', '8000' `
    -WorkingDirectory $pythonDir -PassThru

Start-Sleep -Seconds 3

Write-Host '[2/2] Iniciando Backend Java Spring Boot en http://127.0.0.1:8080 ...' -ForegroundColor Green
try {
    Push-Location $javaDir
    & .\mvnw.cmd spring-boot:run
} finally {
    Pop-Location
    if ($pyProc -and -not $pyProc.HasExited) {
        Stop-Process -Id $pyProc.Id -Force
        Write-Host 'Motor Python detenido.' -ForegroundColor Yellow
    }
}
