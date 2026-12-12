#Requires -RunAsAdministrator
<#
.SYNOPSIS
  RNF-05 / PN-05 — Respaldo diario de los PDFs y metadata.json con:
  - manifiesto SHA-256 de cada archivo + hash del ZIP
  - retención de las últimas 7 copias
  - copia en un DESTINO EXTERNO al servidor (control E-05 del Informe de Unidad II: "respaldo
    externo"; Tabla 6: "Azure y destino externo, almacenamiento controlado, sin acceso público").
    Ejemplos: Azure Files / Blob privado, o carpeta compartida en MATTEOXPC accesible solo por Tailscale.
  - log en <Destino>\logs

.EJEMPLO
  .\04_backup.ps1
  .\04_backup.ps1 -Destino F:\Backups\ProjectSevera -CopiaRemota \\100.x.y.z\backups

.IMPORTANTE (Azure)
  En las VM de Azure la unidad D: es un disco TEMPORAL que se borra al redimensionar
  o redistribuir la VM. NO usar D: para respaldos: usar un disco de datos (F:), Azure
  Files o la copia remota.
#>
param(
    [string]$Origen      = "C:\ProjectSevera\data",     # contiene \pdfs y metadata.json
    [string]$Destino     = "C:\Backups\ProjectSevera",
    [string]$CopiaRemota = "",          # destino externo (E-05). Si se deja vacío, se avisa en el log.
    [int]   $Retencion   = 7
)
$ErrorActionPreference = "Stop"
$sello = Get-Date -Format "yyyyMMdd_HHmmss"
$logDir = Join-Path $Destino "logs"
New-Item -ItemType Directory -Force -Path $Destino, $logDir | Out-Null
$log = Join-Path $logDir "backup_$sello.log"
function Log($m) { $l = "{0:yyyy-MM-dd HH:mm:ss}  {1}" -f (Get-Date), $m; Add-Content $log $l; Write-Host $l }

try {
    $reloj = [Diagnostics.Stopwatch]::StartNew()
    Log "Inicio respaldo. Origen=$Origen"
    $pdfs = Join-Path $Origen "pdfs"
    $meta = Join-Path $Origen "metadata.json"
    if (-not (Test-Path $pdfs) -or -not (Test-Path $meta)) { throw "No existe $pdfs o $meta" }

    # 1. Copia a carpeta temporal (instantánea coherente: metadata.json primero)
    $stage = Join-Path $env:TEMP "ps_backup_$sello"
    New-Item -ItemType Directory -Force -Path (Join-Path $stage "pdfs") | Out-Null
    Copy-Item $meta -Destination $stage
    Copy-Item (Join-Path $pdfs "*") -Destination (Join-Path $stage "pdfs") -Recurse

    # 2. Manifiesto SHA-256 por archivo
    $manifiesto = Get-ChildItem $stage -Recurse -File | ForEach-Object {
        [pscustomobject]@{
            ruta   = $_.FullName.Substring($stage.Length + 1)
            bytes  = $_.Length
            sha256 = (Get-FileHash $_.FullName -Algorithm SHA256).Hash
        }
    }
    $manifiesto | Export-Csv (Join-Path $stage "manifest.sha256.csv") -NoTypeInformation -Encoding UTF8
    Log ("Archivos: {0} | Tamaño: {1:N1} MB" -f $manifiesto.Count, (($manifiesto | Measure-Object bytes -Sum).Sum / 1MB))

    # 3. ZIP + hash del ZIP
    $zip = Join-Path $Destino "backup_$sello.zip"
    Compress-Archive -Path (Join-Path $stage "*") -DestinationPath $zip -CompressionLevel Optimal
    $hashZip = (Get-FileHash $zip -Algorithm SHA256).Hash
    Set-Content -Path "$zip.sha256" -Value "$hashZip  backup_$sello.zip"
    Remove-Item $stage -Recurse -Force
    Log "ZIP: $zip  SHA256=$hashZip"

    # 4. Verificación inmediata (el ZIP se puede abrir y su hash coincide)
    Add-Type -AssemblyName System.IO.Compression.FileSystem
    $z = [IO.Compression.ZipFile]::OpenRead($zip); $n = $z.Entries.Count; $z.Dispose()
    if ((Get-FileHash $zip -Algorithm SHA256).Hash -ne $hashZip -or $n -lt $manifiesto.Count) { throw "Verificación del ZIP falló" }
    Log "Verificación OK ($n entradas)"

    # 5. Copia en destino externo (E-05)
    if ($CopiaRemota) {
        Copy-Item $zip, "$zip.sha256" -Destination $CopiaRemota
        $hashRemoto = (Get-FileHash (Join-Path $CopiaRemota (Split-Path $zip -Leaf)) -Algorithm SHA256).Hash
        if ($hashRemoto -ne $hashZip) { throw "La copia externa no coincide con el original" }
        Log "Copia externa verificada en $CopiaRemota"
    } else {
        Log "ADVERTENCIA: sin -CopiaRemota no se cumple el respaldo externo (E-05 del Informe U2)."
    }

    # 6. Retención: conservar las últimas N copias (local y remota)
    foreach ($dir in @($Destino) + @($CopiaRemota | Where-Object { $_ })) {
        Get-ChildItem $dir -Filter "backup_*.zip" | Sort-Object Name -Descending |
            Select-Object -Skip $Retencion | ForEach-Object {
                Remove-Item $_.FullName, "$($_.FullName).sha256" -Force -ErrorAction SilentlyContinue
                Log "Retención: eliminado $($_.Name)"
            }
    }
    Log ("Fin OK en {0:N1} s. Copias actuales: {1}" -f $reloj.Elapsed.TotalSeconds, (Get-ChildItem $Destino -Filter "backup_*.zip").Count)
    exit 0
}
catch {
    Log "ERROR: $($_.Exception.Message)"
    exit 1
}
