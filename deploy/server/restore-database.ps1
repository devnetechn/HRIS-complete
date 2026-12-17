<#
.SYNOPSIS
    Restores an HRIS backup (.dump from backup-database.ps1).

.DESCRIPTION
    -Mode Drill (the monthly restore test; changes nothing in the live database)
        Creates the database hris_restore_drill, restores the backup into it, compares its
        tables with the live database, then drops it. Needs the PostgreSQL administrator
        login (-AdminUser, usually postgres).

    -Mode Replace (disaster recovery: the live data is lost or damaged)
        Stops the HRIS service, renames the live database to <name>_before_restore_<time>
        (it is kept, never dropped), creates a new empty database, restores the backup into
        it and starts the service again. Asks you to type the database name to confirm.
        Needs the PostgreSQL administrator login. Drop the kept database yourself once the
        restored system is checked.

    -Mode Existing
        Restores into a database that already exists and is empty (for example one a DBA
        made on another server). Uses the HRIS login from hris.properties; no administrator.

    Every mode checks the SHA-256 of the backup first (when the .sha256 file is there) and
    stops at the first restore error. The restored data needs the same
    HRIS_DATA_ENCRYPTION_KEY as the server that made the backup.

    The administrator password is asked for; or set $env:PGPASSWORD before running.

.EXAMPLE
    .\restore-database.ps1 -DumpFile C:\HRIS\backups\hris_20270105_013000.dump -Mode Drill
.EXAMPLE
    .\restore-database.ps1 -DumpFile D:\copy\hris_20270105_013000.dump -Mode Replace
#>
[CmdletBinding()]
param(
    [Parameter(Mandatory)]
    [string]$DumpFile,

    [Parameter(Mandatory)]
    [ValidateSet('Drill', 'Replace', 'Existing')]
    [string]$Mode,

    [string]$ConfigFile = 'C:\HRIS\config\hris.properties',
    [string]$AdminUser = 'postgres',
    # For -Mode Existing: the empty database to restore into.
    [string]$TargetDatabase = '',
    [string]$ServiceName = 'hris-backend',
    [string]$LogDir = 'C:\HRIS\logs',
    [string]$PgBin = ''
)

$ErrorActionPreference = 'Stop'
Set-StrictMode -Version Latest
. (Join-Path $PSScriptRoot 'hris-common.ps1')

$log = Join-Path $LogDir 'restore.log'
$db = Get-HrisDatabase -ConfigFile $ConfigFile
$bin = Find-PgBin -PgBin $PgBin
$psql = Join-Path $bin 'psql.exe'
$pgRestore = Join-Path $bin 'pg_restore.exe'

function Invoke-Sql([string]$User, [string]$Password, [string]$Database, [string]$Sql) {
    $env:PGPASSWORD = $Password
    try {
        return Invoke-Native $psql @('--host', $db.Host, '--port', $db.Port, '--username', $User,
            '--dbname', $Database, '--no-password', '--no-psqlrc', '-v', 'ON_ERROR_STOP=1', '-q', '-A', '-t',
            '-c', $Sql)
    } finally {
        Remove-Item Env:\PGPASSWORD -ErrorAction SilentlyContinue
    }
}

function Get-TableCounts([string]$Database) {
    $sql = @"
SELECT string_agg(format('SELECT %L || ''|'' || count(*) FROM public.%I', table_name, table_name), ' UNION ALL ' ORDER BY table_name)
FROM information_schema.tables WHERE table_schema = 'public' AND table_type = 'BASE TABLE'
"@
    $query = (Invoke-Sql $db.User $db.Password $Database $sql) -join ''
    $counts = [ordered]@{}
    if (-not $query) { return $counts }
    foreach ($line in Invoke-Sql $db.User $db.Password $Database $query) {
        $parts = $line.Split('|')
        if ($parts.Count -eq 2) { $counts[$parts[0]] = [long]$parts[1] }
    }
    return $counts
}

function Get-SchemaVersion([string]$Database) {
    return ((Invoke-Sql $db.User $db.Password $Database `
        "SELECT max(version::int) FROM public.flyway_schema_history WHERE success") -join '').Trim()
}

function Restore-Into([string]$Database) {
    $existing = (Invoke-Sql $db.User $db.Password $Database `
        "SELECT count(*) FROM information_schema.tables WHERE table_schema = 'public'") -join ''
    if ([int]$existing -ne 0) { throw "Database $Database is not empty ($existing tables). Nothing was restored." }
    Write-HrisLog $log 'INFO' "Restoring $DumpFile into $Database ..."
    $env:PGPASSWORD = $db.Password
    try {
        Invoke-Native $pgRestore @('--host', $db.Host, '--port', $db.Port, '--username', $db.User,
            '--dbname', $Database, '--no-password', '--no-owner', '--no-privileges', '--clean', '--if-exists',
            '--exit-on-error', '--single-transaction', $DumpFile) | Out-Null
    } finally {
        Remove-Item Env:\PGPASSWORD -ErrorAction SilentlyContinue
    }
    $version = Get-SchemaVersion $Database
    Write-HrisLog $log 'INFO' "Restore into $Database finished; schema version $version."
    return $version
}

function Read-AdminPassword {
    if ($env:PGPASSWORD) { return $env:PGPASSWORD }
    $secure = Read-Host -AsSecureString "Password of the PostgreSQL login $AdminUser"
    return [Runtime.InteropServices.Marshal]::PtrToStringBSTR([Runtime.InteropServices.Marshal]::SecureStringToBSTR($secure))
}

function Assert-Identifier([string]$name) {
    if ($name -notmatch '^[a-z_][a-z0-9_]{0,62}$') { throw "Unsupported database or login name: $name" }
}

# --- checks before anything changes
if (-not (Test-Path $DumpFile)) { throw "Backup file not found: $DumpFile" }
$DumpFile = (Resolve-Path $DumpFile).Path
$sumFile = "$DumpFile.sha256"
if (Test-Path $sumFile) {
    $expected = ((Get-Content $sumFile -Raw).Trim() -split '\s+')[0].ToLowerInvariant()
    $actual = (Get-FileHash -Algorithm SHA256 $DumpFile).Hash.ToLowerInvariant()
    if ($expected -ne $actual) { throw "The backup file is damaged: its SHA-256 does not match $sumFile." }
    Write-HrisLog $log 'INFO' "SHA-256 of $DumpFile checked."
} else {
    Write-HrisLog $log 'WARN' "No $sumFile; the file cannot be checked for damage."
}
Invoke-Native $pgRestore @('--list', $DumpFile) | Out-Null
Assert-Identifier $db.Database
Assert-Identifier $db.User

switch ($Mode) {
    'Existing' {
        if (-not $TargetDatabase) { throw '-Mode Existing needs -TargetDatabase.' }
        Assert-Identifier $TargetDatabase
        $version = Restore-Into $TargetDatabase
        $counts = Get-TableCounts $TargetDatabase
        Write-HrisLog $log 'INFO' "Restored $($counts.Count) tables into $TargetDatabase."
        $counts.GetEnumerator() | ForEach-Object { '{0,-40} {1,10}' -f $_.Key, $_.Value } | Write-Host
    }

    'Drill' {
        Assert-Identifier $AdminUser
        $adminPassword = Read-AdminPassword
        $drill = 'hris_restore_drill'
        Invoke-Sql $AdminUser $adminPassword 'postgres' "DROP DATABASE IF EXISTS $drill" | Out-Null
        Invoke-Sql $AdminUser $adminPassword 'postgres' "CREATE DATABASE $drill OWNER $($db.User) ENCODING 'UTF8' TEMPLATE template0" | Out-Null
        try {
            $version = Restore-Into $drill
            $restored = Get-TableCounts $drill
            $live = Get-TableCounts $db.Database
            $liveVersion = Get-SchemaVersion $db.Database
            Write-Host ''
            Write-Host ('{0,-40} {1,12} {2,12}' -f 'Table', 'Backup', 'Live now')
            foreach ($table in $live.Keys) {
                $b = if ($restored.Contains($table)) { $restored[$table] } else { 'MISSING' }
                Write-Host ('{0,-40} {1,12} {2,12}' -f $table, $b, $live[$table])
            }
            $missing = @($live.Keys | Where-Object { -not $restored.Contains($_) })
            if ($missing.Count -gt 0 -and $version -eq $liveVersion) {
                throw "The restored copy lacks tables: $($missing -join ', ')"
            }
            Write-HrisLog $log 'INFO' ("Restore drill PASSED: $($restored.Count) tables, schema version $version " +
                "(live: $liveVersion). Live rows may be higher than the backup: they include today's work.")
        } finally {
            Invoke-Sql $AdminUser $adminPassword 'postgres' "DROP DATABASE IF EXISTS $drill" | Out-Null
        }
    }

    'Replace' {
        Assert-Identifier $AdminUser
        Write-Host "This replaces the live database '$($db.Database)' with $DumpFile."
        Write-Host 'Everything entered after that backup was made will be missing from the restored system.'
        $answer = Read-Host "Type the database name ($($db.Database)) to continue"
        if ($answer -ne $db.Database) { throw 'Not confirmed. Nothing was changed.' }
        $adminPassword = Read-AdminPassword
        $kept = "$($db.Database)_before_restore_$(Get-Date -Format yyyyMMdd_HHmmss)"

        $service = Get-Service $ServiceName -ErrorAction SilentlyContinue
        if ($service -and $service.Status -ne 'Stopped') {
            Write-HrisLog $log 'INFO' "Stopping service $ServiceName ..."
            Stop-Service $ServiceName
            $service.WaitForStatus('Stopped', [TimeSpan]::FromMinutes(2))
        }
        Invoke-Sql $AdminUser $adminPassword 'postgres' ("SELECT pg_terminate_backend(pid) FROM pg_stat_activity " +
            "WHERE datname = '$($db.Database)' AND pid <> pg_backend_pid()") | Out-Null
        Invoke-Sql $AdminUser $adminPassword 'postgres' "ALTER DATABASE $($db.Database) RENAME TO $kept" | Out-Null
        Write-HrisLog $log 'INFO' "The live database was renamed to $kept (kept)."
        Invoke-Sql $AdminUser $adminPassword 'postgres' "CREATE DATABASE $($db.Database) OWNER $($db.User) ENCODING 'UTF8' TEMPLATE template0" | Out-Null
        Invoke-Sql $AdminUser $adminPassword 'postgres' "REVOKE ALL ON DATABASE $($db.Database) FROM PUBLIC; GRANT CONNECT ON DATABASE $($db.Database) TO $($db.User)" | Out-Null
        try {
            $version = Restore-Into $db.Database
        } catch {
            Write-HrisLog $log 'ERROR' ("Restore failed: $($_.Exception.Message). The old database is still there as " +
                "$kept. To go back: drop $($db.Database), then ALTER DATABASE $kept RENAME TO $($db.Database).")
            throw
        }
        if ($service) {
            Start-Service $ServiceName
            Write-HrisLog $log 'INFO' "Service $ServiceName started."
        }
        Write-HrisLog $log 'INFO' ("Restore complete (schema version $version). Sign in and check recent records. " +
            "When satisfied, drop the old copy: DROP DATABASE $kept;")
    }
}
exit 0
