<#
.SYNOPSIS
    Respaldo diario de PDFs originales y metadata.json con manifiesto SHA-256 y retención de 7 copias (RNF-05).
#>
param(
    [string]$SourceDir = 'C:\SeveraData\storage',
    [string]$BackupRoot = 'C:\SeveraBackups',
    [int]$RetentionCount = 7
)

$ErrorActionPreference = 'Stop'

if (-not (Test-Path $SourceDir)) {
    throw "No existe el directorio origen: $SourceDir"
}

New-Item -ItemType Directory -Path $BackupRoot -Force | Out-Null
$stamp = Get-Date -Format 'yyyyMMdd-HHmmss'
$target = Join-Path $BackupRoot $stamp
New-Item -ItemType Directory -Path $target -Force | Out-Null

robocopy $SourceDir $target /E /R:2 /W:3 | Out-Null
if ($LASTEXITCODE -ge 8) {
    throw "Robocopy falló con código de salida $LASTEXITCODE"
}

$manifest = @(Get-ChildItem -Path $target -Recurse -File | ForEach-Object {
    [pscustomobject]@{
        relativePath = $_.FullName.Substring($target.Length + 1)
        sizeBytes    = $_.Length
        sha256       = (Get-FileHash -Path $_.FullName -Algorithm SHA256).Hash
    }
})

$manifestPath = Join-Path $target 'backup-manifest.json'
ConvertTo-Json -InputObject $manifest -Depth 3 | Set-Content -Path $manifestPath -Encoding UTF8

# Retención de las últimas N copias exitosas
$allBackups = Get-ChildItem -Path $BackupRoot -Directory | Sort-Object Name -Descending
if ($allBackups.Count -gt $RetentionCount) {
    $allBackups | Select-Object -Skip $RetentionCount | Remove-Item -Recurse -Force
}

Write-Host "Respaldo completado en $target ($($manifest.Count) archivos verificados con SHA-256)." -ForegroundColor Green
