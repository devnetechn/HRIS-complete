<#
.SYNOPSIS
    Sets up an HRIS workstation: installs an HRIS application (optional) and points it at the HRIS server.

.DESCRIPTION
    Run in an elevated PowerShell (Run as administrator) on each office PC.
      1. Installs the given installer quietly, if -MsiFile is given: HRIS-HR-<version>.msi,
         HRIS-Timekeeping-<version>.msi or HRIS-Payroll-<version>.msi. For a second application
         on the same PC, run the script again with its installer.
      2. Copies the server's CA file (hris-truststore.p12) to C:\ProgramData\HRIS\.
      3. Writes C:\ProgramData\HRIS\client.properties with the server address, for every
         user of the PC. Nothing secret is written: the truststore holds only the public CA
         certificate.

    A user's own %APPDATA%\HRIS\client.properties, or the HRIS_SERVER_URL environment
    variable, still takes priority (for example for a test server).

.EXAMPLE
    .\configure-workstation.ps1 -ServerUrl https://payroll-server:8443 -TruststoreFile \\payroll-server\hris-setup\hris-truststore.p12 -MsiFile \\payroll-server\hris-setup\HRIS-Payroll-1.0.0.msi
#>
[CmdletBinding()]
param(
    [Parameter(Mandatory)]
    [ValidatePattern('^https://[^/\s]+$')]
    [string]$ServerUrl,

    # hris-truststore.p12 made by new-tls-certificate.ps1. Leave out when the server has a
    # purchased certificate (or one Windows and Java already trust).
    [string]$TruststoreFile = '',

    [string]$MsiFile = '',

    [string]$ConfigDir = (Join-Path $env:ProgramData 'HRIS')
)

$ErrorActionPreference = 'Stop'
Set-StrictMode -Version Latest

if ($MsiFile) {
    $principal = New-Object Security.Principal.WindowsPrincipal([Security.Principal.WindowsIdentity]::GetCurrent())
    if (-not $principal.IsInRole([Security.Principal.WindowsBuiltInRole]::Administrator)) {
        throw 'Installing the MSI needs PowerShell opened with "Run as administrator".'
    }
    if (-not (Test-Path $MsiFile)) { throw "MSI not found: $MsiFile" }
    $msiLog = Join-Path $env:TEMP 'hris-install.log'
    Write-Host "Installing $MsiFile ..."
    $process = Start-Process msiexec.exe -ArgumentList '/i', "`"$MsiFile`"", '/qn', '/norestart', '/l*v', "`"$msiLog`"" -Wait -PassThru
    if ($process.ExitCode -notin 0, 3010) { throw "The installer failed (exit code $($process.ExitCode)). Log: $msiLog" }
    Write-Host 'HRIS installed (Start menu: HRIS).'
}

New-Item -ItemType Directory -Force $ConfigDir | Out-Null
$lines = @(
    '# HRIS desktop settings for every user of this PC. Written by configure-workstation.ps1.',
    "hris.server.url=$ServerUrl"
)
if ($TruststoreFile) {
    if (-not (Test-Path $TruststoreFile)) { throw "Truststore not found: $TruststoreFile" }
    $target = Join-Path $ConfigDir 'hris-truststore.p12'
    Copy-Item $TruststoreFile $target -Force
    $lines += "hris.client.truststore.path=$($target.Replace('\', '/'))"
    # Not a secret: the file holds only the public CA certificate.
    $lines += 'hris.client.truststore.password=hris-truststore'
}
$file = Join-Path $ConfigDir 'client.properties'
Set-Content -Path $file -Value $lines -Encoding ascii
Write-Host "Wrote $file"

# Can this PC reach the server?
$uri = [Uri]$ServerUrl
$reachable = Test-NetConnection -ComputerName $uri.Host -Port $uri.Port -WarningAction SilentlyContinue
if ($reachable.TcpTestSucceeded) {
    Write-Host "The server $($uri.Host):$($uri.Port) answers."
} else {
    Write-Warning "Cannot reach $($uri.Host):$($uri.Port). Check the name, the network and the server firewall."
}
