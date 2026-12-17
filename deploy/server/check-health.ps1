<#
.SYNOPSIS
    Checks that the HRIS server answers and that the nightly backup ran. Run by the
    "HRIS health check" scheduled task every 5 minutes.

.DESCRIPTION
    Checks:
      1. GET <Url>/actuator/health answers {"status":"UP"} within 10 seconds. UP means the
         application runs, the database answers and the disk has free space.
      2. The newest backup in -BackupDir is younger than -MaxBackupAgeHours.
      3. The HTTPS certificate expires in more than -CertificateWarningDays days.

    A failed check writes a warning or error to the Windows Application event log (source
    "HRIS"), and to <LogDir>\health.log. A problem is reported once when it starts and once
    when it ends, not every 5 minutes. The exit code is 0 when every check passed.

    The server certificate is checked against -CaCertificate (hris-ca.cer), so the CA does
    not have to be in the Windows certificate store. Without -CaCertificate the Windows
    store is used (purchased or Active Directory certificate).
#>
[CmdletBinding()]
param(
    [string]$Url = 'https://localhost:8443',
    [string]$CaCertificate = 'C:\HRIS\config\hris-ca.cer',
    [string]$BackupDir = 'C:\HRIS\backups',
    [int]$MaxBackupAgeHours = 26,
    [int]$CertificateWarningDays = 30,
    [string]$LogDir = 'C:\HRIS\logs',
    # Checks only that the server answers UP; no backup or certificate check, no logging.
    # Used by install-server.ps1 while it waits for the service to start.
    [switch]$ServerOnly
)

$ErrorActionPreference = 'Stop'
Set-StrictMode -Version Latest

if (-not ('HrisTls' -as [type])) {
    Add-Type -TypeDefinition @'
using System;
using System.Net;
using System.Net.Security;
using System.Security.Cryptography.X509Certificates;

public static class HrisTls {
    public static X509Certificate2 Root;
    public static DateTime ServerNotAfter = DateTime.MaxValue;
    public static readonly RemoteCertificateValidationCallback Callback = Validate;

    public static bool Validate(object sender, X509Certificate certificate, X509Chain chain, SslPolicyErrors errors) {
        if (certificate == null) return false;
        X509Certificate2 server = new X509Certificate2(certificate);
        ServerNotAfter = server.NotAfter;
        if (Root == null) return errors == SslPolicyErrors.None;
        // The name must match; the only accepted chain problem is the private root not being in the store.
        if ((errors & (SslPolicyErrors.RemoteCertificateNameMismatch | SslPolicyErrors.RemoteCertificateNotAvailable)) != 0) return false;
        X509Chain own = new X509Chain();
        own.ChainPolicy.RevocationMode = X509RevocationMode.NoCheck;
        own.ChainPolicy.VerificationFlags = X509VerificationFlags.AllowUnknownCertificateAuthority;
        own.ChainPolicy.ExtraStore.Add(Root);
        if (!own.Build(server)) return false;
        X509Certificate2 top = own.ChainElements[own.ChainElements.Count - 1].Certificate;
        return top.Thumbprint == Root.Thumbprint;
    }
}
'@
}

function Write-HealthLog([string]$level, [string]$message) {
    $line = '{0} {1} {2}' -f (Get-Date -Format 'yyyy-MM-ddTHH:mm:sszzz'), $level, $message
    if (Test-Path $LogDir) { Add-Content -Path (Join-Path $LogDir 'health.log') -Value $line -Encoding UTF8 }
    Write-Host $line
}

function Write-HrisEvent([string]$type, [int]$id, [string]$message) {
    try {
        if ([Diagnostics.EventLog]::SourceExists('HRIS')) {
            Write-EventLog -LogName Application -Source 'HRIS' -EntryType $type -EventId $id -Message $message
        }
    } catch {
        # Reading the event sources needs rights this account may not have; the health log still has it.
    }
}

$problems = [ordered]@{}

# 1. Application, database and disk
if ($CaCertificate -and (Test-Path $CaCertificate)) {
    [HrisTls]::Root = New-Object Security.Cryptography.X509Certificates.X509Certificate2 $CaCertificate
}
[Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12
[Net.ServicePointManager]::ServerCertificateValidationCallback = [HrisTls]::Callback
try {
    $request = [Net.HttpWebRequest]::Create("$($Url.TrimEnd('/'))/actuator/health")
    $request.Timeout = 10000
    $response = $request.GetResponse()
    $reader = New-Object IO.StreamReader $response.GetResponseStream()
    $body = $reader.ReadToEnd()
    $response.Close()
    if ($body -notmatch '"status"\s*:\s*"UP"') { $problems['server'] = "The server answered but is not healthy: $body" }
} catch [Net.WebException] {
    $status = $null
    if ($_.Exception.Response) { $status = [int]$_.Exception.Response.StatusCode }
    if ($status -eq 503) {
        $problems['server'] = 'The server runs but reports DOWN (database not reachable or disk full).'
    } else {
        $problems['server'] = "The server does not answer at $Url ($($_.Exception.Message))"
    }
}

if ($ServerOnly) {
    if ($problems.Count -eq 0) { exit 0 }
    $problems.Values | ForEach-Object { Write-Host "PROBLEM: $_" }
    exit 1
}

# 2. Backups
$newest = Get-ChildItem -Path $BackupDir -Filter '*.dump' -ErrorAction SilentlyContinue |
    Sort-Object LastWriteTime -Descending | Select-Object -First 1
if (-not $newest) {
    $problems['backup'] = "No backup file in $BackupDir."
} elseif ($newest.LastWriteTime -lt (Get-Date).AddHours(-$MaxBackupAgeHours)) {
    $problems['backup'] = "The newest backup is from $($newest.LastWriteTime.ToString('yyyy-MM-dd HH:mm')); the nightly backup did not run."
}

# 3. Certificate
if ([HrisTls]::ServerNotAfter -ne [DateTime]::MaxValue) {
    $days = [int]([HrisTls]::ServerNotAfter - (Get-Date)).TotalDays
    if ($days -le $CertificateWarningDays) {
        $problems['certificate'] = "The HTTPS certificate expires in $days days ($([HrisTls]::ServerNotAfter.ToString('yyyy-MM-dd'))). Renew it with new-tls-certificate.ps1."
    }
}

# Report changes only, so a long outage gives one event, not one every 5 minutes.
$stateFile = Join-Path $LogDir 'health.state'
$previous = @()
if (Test-Path $stateFile) { $previous = @(Get-Content $stateFile | Where-Object { $_ }) }

foreach ($key in $problems.Keys) {
    if ($previous -notcontains $key) {
        Write-HealthLog 'ERROR' $problems[$key]
        Write-HrisEvent 'Error' 1001 "HRIS health check: $($problems[$key])"
    }
}
foreach ($key in $previous) {
    if (-not $problems.Contains($key)) {
        Write-HealthLog 'INFO' "Resolved: $key"
        Write-HrisEvent 'Information' 1000 "HRIS health check: the $key problem is resolved."
    }
}
if (Test-Path $LogDir) { Set-Content -Path $stateFile -Value @($problems.Keys) -Encoding UTF8 }

if ($problems.Count -eq 0) {
    Write-Verbose 'All checks passed.'
    exit 0
}
$problems.Values | ForEach-Object { Write-Host "PROBLEM: $_" }
exit 1
