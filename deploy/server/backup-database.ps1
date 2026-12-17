<#
.SYNOPSIS
    Backs up the HRIS database with pg_dump. Run nightly by the "HRIS nightly backup"
    scheduled task, and by install-server.ps1 before an upgrade.

.DESCRIPTION
    1. Reads the database address, login and password from hris.properties
       (HRIS_DB_URL, HRIS_DB_USERNAME, HRIS_DB_PASSWORD).
    2. Writes hris_<yyyyMMdd_HHmmss>.dump (pg_dump custom format, compressed) to -BackupDir,
       first under a .partial name, so a broken run never looks like a good backup.
    3. Checks the file with pg_restore --list, and writes its SHA-256 next to it (.sha256).
    4. Copies both files to -CopyTo (another disk, a NAS share), if given.
    5. Deletes old backups: keeps the newest -KeepDaily backups, plus the first backup of
       each of the last -KeepMonthly months. The same rule is applied in -CopyTo.

    The dump holds all HRIS data, including employee documents. Government IDs and documents
    stay encrypted inside it; names, addresses, salaries and payroll do not. Keep backups where
    only administrators can read them. Keep the encryption key (HRIS_DATA_ENCRYPTION_KEY)
    somewhere else: a restore needs it, and a thief should not find both together.

    Writes to <LogDir>\backup.log and, on failure, to the Application event log (source HRIS).
    Exit code 0 on success.
#>
[CmdletBinding()]
param(
    [string]$ConfigFile = 'C:\HRIS\config\hris.properties',
    [string]$BackupDir = 'C:\HRIS\backups',
    # A second place for the backups: another physical disk or a NAS share (\\nas\hris-backups).
    [string]$CopyTo = '',
    [ValidateRange(1, 365)]
    [int]$KeepDaily = 14,
    [ValidateRange(0, 120)]
    [int]$KeepMonthly = 12,
    [string]$LogDir = 'C:\HRIS\logs',
    # Folder of pg_dump.exe. Found automatically under C:\Program Files\PostgreSQL when empty.
    [string]$PgBin = '',
    # Added to the file name, for example "before-upgrade".
    [ValidatePattern('^[A-Za-z0-9-]*$')]
    [string]$Label = ''
)

$ErrorActionPreference = 'Stop'
Set-StrictMode -Version Latest
. (Join-Path $PSScriptRoot 'hris-common.ps1')

$log = Join-Path $LogDir 'backup.log'
try {
    $db = Get-HrisDatabase -ConfigFile $ConfigFile
    $bin = Find-PgBin -PgBin $PgBin
    New-Item -ItemType Directory -Force $BackupDir | Out-Null

    $stamp = Get-Date -Format 'yyyyMMdd_HHmmss'
    $name = "$($db.Database)_$stamp"
    if ($Label) { $name += "_$Label" }
    $file = Join-Path $BackupDir "$name.dump"
    $partial = "$file.partial"

    Write-HrisLog $log 'INFO' "Backup of $($db.Database) on $($db.Host):$($db.Port) started."
    $env:PGPASSWORD = $db.Password
    try {
        Invoke-Native (Join-Path $bin 'pg_dump.exe') @('--host', $db.Host, '--port', $db.Port,
            '--username', $db.User, '--dbname', $db.Database, '--format=custom', '--compress=6',
            '--no-password', '--file', $partial)
        Invoke-Native (Join-Path $bin 'pg_restore.exe') @('--list', $partial) | Out-Null
    } finally {
        Remove-Item Env:\PGPASSWORD -ErrorAction SilentlyContinue
    }
    Move-Item $partial $file
    $hash = (Get-FileHash -Algorithm SHA256 $file).Hash.ToLowerInvariant()
    Set-Content -Path "$file.sha256" -Value "$hash  $(Split-Path $file -Leaf)" -Encoding ascii
    $size = '{0:N1} MB' -f ((Get-Item $file).Length / 1MB)
    Write-HrisLog $log 'INFO' "Backup written: $file ($size, SHA-256 $hash)."

    $targets = @($BackupDir)
    if ($CopyTo) {
        New-Item -ItemType Directory -Force $CopyTo | Out-Null
        Copy-Item $file, "$file.sha256" -Destination $CopyTo
        $copy = Join-Path $CopyTo (Split-Path $file -Leaf)
        if ((Get-FileHash -Algorithm SHA256 $copy).Hash.ToLowerInvariant() -ne $hash) {
            throw "The copy in $CopyTo does not match the backup (SHA-256 differs)."
        }
        Write-HrisLog $log 'INFO' "Copied to $CopyTo and checked."
        $targets += $CopyTo
    }

    foreach ($dir in $targets) {
        $removed = Remove-OldBackups -Directory $dir -KeepDaily $KeepDaily -KeepMonthly $KeepMonthly
        if ($removed.Count -gt 0) {
            Write-HrisLog $log 'INFO' "Deleted $($removed.Count) old backup(s) in ${dir}: $($removed -join ', ')"
        }
    }
    Get-ChildItem $BackupDir -Filter '*.partial' -ErrorAction SilentlyContinue |
        Where-Object { $_.LastWriteTime -lt (Get-Date).AddDays(-1) } | Remove-Item -Force
    exit 0
} catch {
    $message = "Backup FAILED: $($_.Exception.Message)"
    Write-HrisLog $log 'ERROR' $message
    Write-HrisEvent 'Error' 1101 "HRIS: $message"
    if ((Get-Variable partial -ErrorAction SilentlyContinue) -and (Test-Path $partial)) { Remove-Item $partial -Force }
    exit 1
}
