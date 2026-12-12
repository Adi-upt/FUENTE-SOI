#Requires -RunAsAdministrator
<#
.SYNOPSIS
  Programa 04_backup.ps1 todos los días a las 02:00 como SYSTEM.
.EJEMPLO
  .\06_tarea_backup_diario.ps1 -Script C:\ProjectSevera\scripts\04_backup.ps1
#>
param(
    [string]$Script = "C:\ProjectSevera\scripts\04_backup.ps1",
    [string]$Hora   = "02:00",
    [string]$ArgsBackup = ""     # ej. '-CopiaRemota \\100.x.y.z\backups'
)
$accion  = New-ScheduledTaskAction -Execute "powershell.exe" `
           -Argument "-NoProfile -ExecutionPolicy Bypass -File `"$Script`" $ArgsBackup"
$disparo = New-ScheduledTaskTrigger -Daily -At $Hora
$cuenta  = New-ScheduledTaskPrincipal -UserId "SYSTEM" -LogonType ServiceAccount -RunLevel Highest
$ajustes = New-ScheduledTaskSettingsSet -StartWhenAvailable -ExecutionTimeLimit (New-TimeSpan -Hours 1) `
           -RestartCount 2 -RestartInterval (New-TimeSpan -Minutes 10)
Register-ScheduledTask -TaskName "ProjectSevera-Backup-Diario" -Action $accion -Trigger $disparo `
    -Principal $cuenta -Settings $ajustes -Description "RNF-05: respaldo diario PDFs + metadata.json (7 copias)" -Force

# Ejecutar una vez para comprobar
Start-ScheduledTask -TaskName "ProjectSevera-Backup-Diario"
Start-Sleep 20
Get-ScheduledTaskInfo -TaskName "ProjectSevera-Backup-Diario" | Format-List LastRunTime, LastTaskResult, NextRunTime
Write-Host "LastTaskResult = 0 significa éxito."
