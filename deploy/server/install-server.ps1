<#
.SYNOPSIS
    Installs or upgrades the HRIS backend on Windows Server, as the Windows service "hris-backend".

.DESCRIPTION
    Run in an elevated PowerShell (Run as administrator) on the server. Safe to run again: the
    second and later runs are an upgrade (new hris-backend.jar), and they never overwrite
    hris.properties.

    First install:
      1. Creates C:\HRIS\{app,config,logs,backups,scripts,service}, with access for
         Administrators and SYSTEM only. The service account "NT SERVICE\hris-backend" may read
         app, config and service, and write logs. It has no other rights on the server.
      2. Copies hris.properties.example to config\hris.properties if that file does not exist.
      3. Installs the service with WinSW (-WinSWExe), starting automatically after PostgreSQL,
         restarting after a crash.
      4. Registers the event log source "HRIS", opens the HTTPS port for the Domain and Private
         firewall profiles, and creates two scheduled tasks (running as SYSTEM):
           "HRIS nightly backup"  daily at -BackupTime
           "HRIS health check"    every 5 minutes
      5. Starts the service if hris.properties is complete; else lists what to fill in.

    Upgrade (the service exists):
      1. Backs up the database (label "before-upgrade"). Stops if the backup fails.
      2. Stops the service, keeps the old jar as hris-backend.jar.previous, copies the new one.
      3. Starts the service and waits until it answers. Database changes (Flyway migrations)
         run automatically at this start.

.EXAMPLE
    .\install-server.ps1 -JarFile D:\release\hris-backend.jar -WinSWExe D:\release\WinSW-x64.exe -JavaHome 'C:\Program Files\Eclipse Adoptium\jre-21.0.5.11-hotspot'
.EXAMPLE
    .\install-server.ps1 -JarFile D:\release\hris-backend.jar          # upgrade
#>
[CmdletBinding()]
param(
    [Parameter(Mandatory)]
    [string]$JarFile,

    # WinSW 2.12 (WinSW-x64.exe from https://github.com/winsw/winsw/releases). Needed on the first install.
    [string]$WinSWExe = '',

    # A Java 21 runtime (Eclipse Temurin 21 JRE). Defaults to JAVA_HOME.
    [string]$JavaHome = $env:JAVA_HOME,

    [string]$InstallDir = 'C:\HRIS',
    [string]$MaxHeap = '2g',
    [int]$Port = 8443,

    # Second backup location: another disk or a NAS share. The task runs as SYSTEM, so a share
    # must allow the server's computer account (DOMAIN\SERVERNAME$) to write.
    [string]$BackupCopyTo = '',
    [ValidatePattern('^\d{2}:\d{2}$')]
    [string]$BackupTime = '01:30'
)

$ErrorActionPreference = 'Stop'
Set-StrictMode -Version Latest
. (Join-Path $PSScriptRoot 'hris-common.ps1')

$serviceName = 'hris-backend'
$serviceAccount = "NT SERVICE\$serviceName"

function Step([string]$text) { Write-Host ''; Write-Host "== $text" }

# ---------------------------------------------------------------- checks
$principal = New-Object Security.Principal.WindowsPrincipal([Security.Principal.WindowsIdentity]::GetCurrent())
if (-not $principal.IsInRole([Security.Principal.WindowsBuiltInRole]::Administrator)) {
    throw 'Run this script in PowerShell opened with "Run as administrator".'
}
if (-not (Test-Path $JarFile)) { throw "Jar not found: $JarFile" }
$javaExe = Join-Path $JavaHome 'bin\java.exe'
if (-not $JavaHome -or -not (Test-Path $javaExe)) { throw 'Java not found. Install Eclipse Temurin 21 (JRE) and pass -JavaHome.' }
$release = Join-Path $JavaHome 'release'
if ((Test-Path $release) -and ((Get-Content $release -Raw) -notmatch 'JAVA_VERSION="21')) {
    throw "Java 21 is required; $JavaHome is another version."
}

$appDir = Join-Path $InstallDir 'app'
$configDir = Join-Path $InstallDir 'config'
$logDir = Join-Path $InstallDir 'logs'
$backupDir = Join-Path $InstallDir 'backups'
$scriptDir = Join-Path $InstallDir 'scripts'
$serviceDir = Join-Path $InstallDir 'service'
$configFile = Join-Path $configDir 'hris.properties'
$service = Get-Service $serviceName -ErrorAction SilentlyContinue
$upgrade = $null -ne $service

if (-not $upgrade -and -not $WinSWExe) { throw 'First install: pass -WinSWExe (WinSW-x64.exe, version 2.12).' }

# ---------------------------------------------------------------- folders and scripts
Step 'Folders'
foreach ($dir in $InstallDir, $appDir, $configDir, $logDir, $backupDir, $scriptDir, $serviceDir, (Join-Path $logDir 'service')) {
    New-Item -ItemType Directory -Force $dir | Out-Null
}
foreach ($script in 'hris-common.ps1', 'backup-database.ps1', 'restore-database.ps1', 'check-health.ps1', 'new-tls-certificate.ps1') {
    Copy-Item (Join-Path $PSScriptRoot $script) $scriptDir -Force
}
if (-not (Test-Path $configFile)) {
    Copy-Item (Join-Path $PSScriptRoot 'hris.properties.example') $configFile
    Write-Host "Created $configFile from the example. Fill it in."
}

# ---------------------------------------------------------------- upgrade: backup and stop
if ($upgrade) {
    Step 'Backup before upgrade'
    & (Join-Path $scriptDir 'backup-database.ps1') -ConfigFile $configFile -BackupDir $backupDir -LogDir $logDir -Label 'before-upgrade'
    if ($LASTEXITCODE -ne 0) { throw 'The backup failed, so the upgrade was not done. See logs\backup.log.' }
    if ($service.Status -ne 'Stopped') {
        Step 'Stopping the service'
        Stop-Service $serviceName
        $service.WaitForStatus('Stopped', [TimeSpan]::FromMinutes(2))
    }
}

Step 'Application'
$jarTarget = Join-Path $appDir 'hris-backend.jar'
if (Test-Path $jarTarget) { Copy-Item $jarTarget "$jarTarget.previous" -Force }
Copy-Item $JarFile $jarTarget -Force
Write-Host "Installed $jarTarget ($('{0:N0}' -f ((Get-Item $jarTarget).Length / 1MB)) MB)"

# ---------------------------------------------------------------- service definition
Step 'Service definition'
$wrapper = Join-Path $serviceDir "$serviceName.exe"
if ($WinSWExe) { Copy-Item $WinSWExe $wrapper -Force }
$postgres = Find-PostgresService
if ($postgres) { Write-Host "HRIS will start after the PostgreSQL service '$postgres'." }
$xml = New-HrisServiceXml -Template (Join-Path $PSScriptRoot 'hris-backend.xml.template') -JavaExe $javaExe `
    -AppDir $appDir -ConfigFile $configFile -LogDir $logDir -MaxHeap $MaxHeap -PostgresService $postgres
Set-Content -Path (Join-Path $serviceDir "$serviceName.xml") -Value $xml -Encoding UTF8

if (-not $upgrade) {
    Invoke-Native $wrapper @('install') | ForEach-Object { Write-Host $_ }
    # A virtual account: no password, no interactive sign-in, its own identity for file permissions.
    Invoke-Native 'sc.exe' @('config', $serviceName, 'obj=', $serviceAccount) | Out-Null
    Write-Host "Service '$serviceName' installed, running as $serviceAccount."
}

# ---------------------------------------------------------------- permissions
Step 'Permissions'
# By SID, so that this works on Windows in any language: S-1-5-32-544 Administrators, S-1-5-18 SYSTEM.
Invoke-Native 'icacls.exe' @($InstallDir, '/inheritance:r', '/grant:r', '*S-1-5-32-544:(OI)(CI)F', '*S-1-5-18:(OI)(CI)F', "${serviceAccount}:(RX)") | Out-Null
Invoke-Native 'icacls.exe' @($appDir, '/grant:r', "${serviceAccount}:(OI)(CI)RX") | Out-Null
Invoke-Native 'icacls.exe' @($serviceDir, '/grant:r', "${serviceAccount}:(OI)(CI)RX") | Out-Null
Invoke-Native 'icacls.exe' @($configDir, '/grant:r', "${serviceAccount}:(OI)(CI)R") | Out-Null
Invoke-Native 'icacls.exe' @($logDir, '/grant:r', "${serviceAccount}:(OI)(CI)M") | Out-Null
Write-Host "Only Administrators and SYSTEM can open $configDir and $backupDir; the service can read config."

# ---------------------------------------------------------------- event log, firewall, tasks
Step 'Event log, firewall and scheduled tasks'
if (-not [Diagnostics.EventLog]::SourceExists('HRIS')) { New-EventLog -LogName Application -Source 'HRIS' }

$rule = 'HRIS backend (HTTPS)'
if (-not (Get-NetFirewallRule -DisplayName $rule -ErrorAction SilentlyContinue)) {
    New-NetFirewallRule -DisplayName $rule -Direction Inbound -Protocol TCP -LocalPort $Port `
        -Profile Domain, Private -Action Allow | Out-Null
    Write-Host "Firewall: TCP $Port opened for the Domain and Private networks (not Public)."
}

$powershell = Join-Path $env:SystemRoot 'System32\WindowsPowerShell\v1.0\powershell.exe'
$system = New-ScheduledTaskPrincipal -UserId 'S-1-5-18' -LogonType ServiceAccount -RunLevel Highest
$settings = New-ScheduledTaskSettingsSet -StartWhenAvailable -ExecutionTimeLimit (New-TimeSpan -Hours 2) -MultipleInstances IgnoreNew

$backupArgs = "-NoProfile -ExecutionPolicy Bypass -File `"$scriptDir\backup-database.ps1`" -ConfigFile `"$configFile`" -BackupDir `"$backupDir`" -LogDir `"$logDir`""
if ($BackupCopyTo) { $backupArgs += " -CopyTo `"$BackupCopyTo`"" }
Register-ScheduledTask -TaskName 'HRIS nightly backup' -Force -Principal $system -Settings $settings `
    -Action (New-ScheduledTaskAction -Execute $powershell -Argument $backupArgs) `
    -Trigger (New-ScheduledTaskTrigger -Daily -At $BackupTime) `
    -Description 'Backs up the HRIS database (pg_dump). Log: C:\HRIS\logs\backup.log' | Out-Null

$healthArgs = "-NoProfile -ExecutionPolicy Bypass -File `"$scriptDir\check-health.ps1`" -Url https://localhost:$Port -CaCertificate `"$configDir\hris-ca.cer`" -BackupDir `"$backupDir`" -LogDir `"$logDir`""
$every5 = New-ScheduledTaskTrigger -Once -At (Get-Date).Date -RepetitionInterval (New-TimeSpan -Minutes 5)
Register-ScheduledTask -TaskName 'HRIS health check' -Force -Principal $system -Settings $settings `
    -Action (New-ScheduledTaskAction -Execute $powershell -Argument $healthArgs) -Trigger $every5 `
    -Description 'Checks the HRIS server, the backups and the certificate. Log: C:\HRIS\logs\health.log' | Out-Null
Write-Host "Scheduled tasks: 'HRIS nightly backup' at $BackupTime, 'HRIS health check' every 5 minutes."

# ---------------------------------------------------------------- start
Step 'Start'
$missing = Get-MissingHrisSettings $configFile
if ($missing.Count -gt 0) {
    Write-Host "The service was NOT started. Fill in these values in $configFile :"
    $missing | ForEach-Object { Write-Host "  - $_" }
    Write-Host "Then run:  Start-Service $serviceName"
    exit 2
}
Start-Service $serviceName
Write-Host 'Waiting for the server to answer (up to 3 minutes) ...'
$healthy = $false
for ($i = 0; $i -lt 36 -and -not $healthy; $i++) {
    Start-Sleep 5
    & (Join-Path $scriptDir 'check-health.ps1') -Url "https://localhost:$Port" -CaCertificate (Join-Path $configDir 'hris-ca.cer') -ServerOnly *> $null
    $healthy = ($LASTEXITCODE -eq 0)
}
if (-not $healthy) {
    Write-Host "The service started but the server does not answer. Look at $logDir\hris-backend.log."
    if ($upgrade) {
        Write-Host 'To go back to the previous version:'
        Write-Host "  1. Stop-Service $serviceName"
        Write-Host "  2. Copy-Item $jarTarget.previous $jarTarget -Force"
        Write-Host '  3. If the new version changed the database, restore the "before-upgrade" backup with'
        Write-Host '     scripts\restore-database.ps1 -Mode Replace'
        Write-Host "  4. Start-Service $serviceName"
    }
    exit 1
}
Write-Host ''
Write-Host "HRIS is running: https://localhost:$Port"
exit 0
