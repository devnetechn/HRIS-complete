# Helpers shared by the HRIS server scripts. Dot-source it: . (Join-Path $PSScriptRoot 'hris-common.ps1')

function Read-HrisProperties([string]$Path) {
    if (-not (Test-Path $Path)) { throw "Settings file not found: $Path" }
    $values = @{}
    foreach ($line in Get-Content $Path) {
        $trimmed = $line.Trim()
        if (-not $trimmed -or $trimmed.StartsWith('#') -or $trimmed.StartsWith('!')) { continue }
        $at = $trimmed.IndexOfAny([char[]]@('=', ':'))
        if ($at -lt 1) { continue }
        $values[$trimmed.Substring(0, $at).Trim()] = $trimmed.Substring($at + 1).Trim()
    }
    return $values
}

# The database connection, from hris.properties. A Windows environment variable with the same
# name wins, as it does for the server itself.
function Get-HrisDatabase([string]$ConfigFile) {
    $settings = Read-HrisProperties $ConfigFile
    $get = {
        param($name)
        $value = [Environment]::GetEnvironmentVariable($name)
        if (-not $value) { $value = $settings[$name] }
        if (-not $value) { throw "$name is not set in $ConfigFile" }
        return $value
    }
    $url = & $get 'HRIS_DB_URL'
    if ($url -notmatch '^jdbc:postgresql://(?<host>[^:/?]+)(:(?<port>\d+))?/(?<db>[^?]+)') {
        throw "HRIS_DB_URL is not a PostgreSQL JDBC URL: $url"
    }
    $port = '5432'
    if ($Matches['port']) { $port = $Matches['port'] }
    return [pscustomobject]@{
        Host     = $Matches['host']
        Port     = $port
        Database = $Matches['db']
        User     = & $get 'HRIS_DB_USERNAME'
        Password = & $get 'HRIS_DB_PASSWORD'
    }
}

function Find-PgBin([string]$PgBin) {
    if ($PgBin) {
        if (-not (Test-Path (Join-Path $PgBin 'pg_dump.exe'))) { throw "pg_dump.exe not found in $PgBin" }
        return $PgBin
    }
    $found = Get-ChildItem 'C:\Program Files\PostgreSQL\*\bin\pg_dump.exe' -ErrorAction SilentlyContinue |
        Sort-Object { [int]($_.Directory.Parent.Name -replace '\D', '') } -Descending | Select-Object -First 1
    if (-not $found) { throw 'pg_dump.exe not found. Pass -PgBin with the PostgreSQL bin folder.' }
    return $found.DirectoryName
}

# Runs a program; its stderr is collected instead of becoming a PowerShell error. Throws with
# that text when the exit code is not 0. Returns stdout.
function Invoke-Native([string]$Exe, [string[]]$Arguments) {
    $previous = $ErrorActionPreference
    $ErrorActionPreference = 'Continue'
    try {
        $output = & $Exe @Arguments 2>&1
    } finally {
        $ErrorActionPreference = $previous
    }
    $code = $LASTEXITCODE
    $errors = @($output | Where-Object { $_ -is [Management.Automation.ErrorRecord] } | ForEach-Object { "$_" })
    $stdout = @($output | Where-Object { $_ -isnot [Management.Automation.ErrorRecord] } | ForEach-Object { "$_" })
    if ($code -ne 0) {
        throw "$(Split-Path $Exe -Leaf) failed (exit code $code): $(($errors + $stdout) -join ' ')"
    }
    return $stdout
}

function Write-HrisLog([string]$Path, [string]$Level, [string]$Message) {
    $line = '{0} {1} {2}' -f (Get-Date -Format 'yyyy-MM-ddTHH:mm:sszzz'), $Level, $Message
    $dir = Split-Path $Path -Parent
    if ($dir -and -not (Test-Path $dir)) { New-Item -ItemType Directory -Force $dir | Out-Null }
    Add-Content -Path $Path -Value $line -Encoding UTF8
    Write-Host $line
}

function Write-HrisEvent([string]$Type, [int]$Id, [string]$Message) {
    try {
        if ([Diagnostics.EventLog]::SourceExists('HRIS')) {
            Write-EventLog -LogName Application -Source 'HRIS' -EntryType $Type -EventId $Id -Message $Message
        }
    } catch {
        # No right to read event sources: the script's own log still has the message.
    }
}

# Keeps the newest $KeepDaily backups, and the oldest backup of each of the newest
# $KeepMonthly months. Returns the names of the deleted files.
function Remove-OldBackups([string]$Directory, [int]$KeepDaily, [int]$KeepMonthly) {
    $dumps = @(Get-ChildItem -Path $Directory -Filter '*.dump' -File -ErrorAction SilentlyContinue |
        Sort-Object LastWriteTime -Descending)
    $keep = @{}
    $dumps | Select-Object -First $KeepDaily | ForEach-Object { $keep[$_.FullName] = $true }
    $dumps | Group-Object { $_.LastWriteTime.ToString('yyyy-MM') } | Sort-Object Name -Descending |
        Select-Object -First $KeepMonthly | ForEach-Object {
            $first = $_.Group | Sort-Object LastWriteTime | Select-Object -First 1
            $keep[$first.FullName] = $true
        }
    $removed = @()
    foreach ($dump in $dumps) {
        if (-not $keep.ContainsKey($dump.FullName)) {
            Remove-Item $dump.FullName -Force
            Remove-Item "$($dump.FullName).sha256" -Force -ErrorAction SilentlyContinue
            $removed += $dump.Name
        }
    }
    return ,$removed
}

# Settings that must have a value before the service can start. Returns the names that are empty.
function Get-MissingHrisSettings([string]$ConfigFile) {
    $settings = Read-HrisProperties $ConfigFile
    $required = 'HRIS_DB_URL', 'HRIS_DB_USERNAME', 'HRIS_DB_PASSWORD', 'HRIS_DATA_ENCRYPTION_KEY',
        'HRIS_TLS_KEYSTORE_PATH', 'HRIS_TLS_KEYSTORE_PASSWORD', 'HRIS_LOG_DIR'
    $missing = @($required | Where-Object { -not $settings[$_] -and -not [Environment]::GetEnvironmentVariable($_, 'Machine') })
    $key = $settings['HRIS_DATA_ENCRYPTION_KEY']
    if ($key) {
        try {
            if ([Convert]::FromBase64String($key).Length -ne 32) { $missing += 'HRIS_DATA_ENCRYPTION_KEY (must be 32 bytes, Base64)' }
        } catch {
            $missing += 'HRIS_DATA_ENCRYPTION_KEY (not valid Base64)'
        }
    }
    $keystore = $settings['HRIS_TLS_KEYSTORE_PATH']
    if ($keystore -and -not (Test-Path $keystore)) { $missing += "HRIS_TLS_KEYSTORE_PATH (file not found: $keystore)" }
    foreach ($name in $settings.Keys) {
        if ($settings[$name] -match '\\') { $missing += "$name (use / instead of \ in values)" }
    }
    return ,$missing
}

# The WinSW service definition, from hris-backend.xml.template.
function New-HrisServiceXml([string]$Template, [string]$JavaExe, [string]$AppDir, [string]$ConfigFile,
                            [string]$LogDir, [string]$MaxHeap, [string]$PostgresService) {
    $depend = ''
    if ($PostgresService) { $depend = "<depend>$([Security.SecurityElement]::Escape($PostgresService))</depend>" }
    $values = @{
        '{{JavaExe}}'          = $JavaExe
        '{{AppDir}}'           = $AppDir
        '{{ConfigFile}}'       = $ConfigFile
        '{{ConfigFileUrl}}'    = $ConfigFile.Replace('\', '/')
        '{{LogDir}}'           = $LogDir
        '{{MaxHeap}}'          = $MaxHeap
        '{{DependOnPostgres}}' = $depend
    }
    $xml = Get-Content $Template -Raw
    foreach ($key in $values.Keys) {
        $value = $values[$key]
        if ($key -ne '{{DependOnPostgres}}') { $value = [Security.SecurityElement]::Escape($value) }
        $xml = $xml.Replace($key, $value)
    }
    if ($xml -match '\{\{\w+\}\}') { throw "Template value not filled: $($Matches[0])" }
    [xml]$xml | Out-Null   # throws if the result is not well-formed XML
    return $xml
}

# The local PostgreSQL Windows service, so that HRIS starts after it. Empty when PostgreSQL runs elsewhere.
function Find-PostgresService {
    $service = Get-Service -Name 'postgresql*' -ErrorAction SilentlyContinue |
        Sort-Object Name -Descending | Select-Object -First 1
    if ($service) { return $service.Name }
    return ''
}
