<#
.SYNOPSIS
    Creates the HTTPS certificate of the HRIS server, signed by the company's own small CA.

.DESCRIPTION
    Use this when the company has no certificate from an internal CA (Active Directory
    Certificate Services) or a purchased one. If you have a .pfx from such a CA, skip this
    script and set HRIS_TLS_KEYSTORE_PATH to the .pfx (it is a PKCS#12 file).

    The first run creates, in -OutDir:
      hris-ca.p12          The CA's private key. SECRET. After setup, move it to offline
                           storage (USB key in the safe). You need it again only to renew.
      hris-ca.cer          The CA certificate (public). Install it on workstations.
      hris-truststore.p12  The CA certificate for the HRIS desktop app (public, no key).
      hris-server.p12      The server's key and certificate. SECRET. Stays on the server.

    Later runs with an existing hris-ca.p12 reuse the CA and only make a new server
    certificate (renewal, or a new server name). Workstations then need no change.

    Passwords: the script asks for them, or reads $env:HRIS_CA_PASSWORD and
    $env:HRIS_TLS_KEYSTORE_PASSWORD. Put the keystore password in hris.properties as
    HRIS_TLS_KEYSTORE_PASSWORD. The truststore password protects nothing secret (it holds
    only the public CA certificate); it is fixed so that workstations can be configured
    the same way: "hris-truststore".

.EXAMPLE
    .\new-tls-certificate.ps1 -HostName payroll-server, payroll-server.company.local -IpAddress 192.168.1.10
#>
[CmdletBinding()]
param(
    # Every name the workstations use to reach the server. The first is the certificate's CN.
    [Parameter(Mandatory)]
    [string[]]$HostName,

    # IP addresses the workstations may use instead of a name.
    [string[]]$IpAddress = @(),

    [string]$OutDir = 'C:\HRIS\config',

    [string]$Organization = 'HRIS',

    # Browsers and Java accept at most 825 days for a server certificate from a private CA.
    [ValidateRange(30, 825)]
    [int]$ValidityDays = 825,

    # Folder with bin\keytool.exe. Defaults to JAVA_HOME, then to the keytool on PATH.
    [string]$JavaHome = $env:JAVA_HOME
)

$ErrorActionPreference = 'Stop'
Set-StrictMode -Version Latest

function Get-Keytool {
    if ($JavaHome -and (Test-Path (Join-Path $JavaHome 'bin\keytool.exe'))) {
        return (Join-Path $JavaHome 'bin\keytool.exe')
    }
    $cmd = Get-Command keytool.exe -ErrorAction SilentlyContinue
    if ($cmd) { return $cmd.Source }
    throw 'keytool.exe not found. Set JAVA_HOME to the Java 21 folder.'
}

function Get-Secret([string]$envName, [string]$prompt) {
    $value = [Environment]::GetEnvironmentVariable($envName)
    if (-not $value) {
        $secure = Read-Host -AsSecureString $prompt
        $value = [Runtime.InteropServices.Marshal]::PtrToStringBSTR(
            [Runtime.InteropServices.Marshal]::SecureStringToBSTR($secure))
    }
    if ($value.Length -lt 12) { throw "$envName must have at least 12 characters." }
    return $value
}

function Invoke-Keytool([string[]]$arguments) {
    # keytool reports progress on stderr; Windows PowerShell would turn that into an error.
    $previous = $ErrorActionPreference
    $ErrorActionPreference = 'Continue'
    try {
        $output = & $script:keytool @arguments 2>&1 | ForEach-Object { "$_" }
    } finally {
        $ErrorActionPreference = $previous
    }
    if ($LASTEXITCODE -ne 0) {
        throw "keytool $($arguments[0]) failed: $($output -join ' ')"
    }
    $output | ForEach-Object { Write-Verbose $_ }
}

$keytool = Get-Keytool
New-Item -ItemType Directory -Force $OutDir | Out-Null

$caStore = Join-Path $OutDir 'hris-ca.p12'
$caCert = Join-Path $OutDir 'hris-ca.cer'
$trustStore = Join-Path $OutDir 'hris-truststore.p12'
$serverStore = Join-Path $OutDir 'hris-server.p12'

# keytool reads the passwords from these variables (-storepass:env), never from the command line.
$env:HRIS_CA_PASSWORD = Get-Secret 'HRIS_CA_PASSWORD' 'Password of the HRIS CA key (hris-ca.p12)'
$env:HRIS_TLS_KEYSTORE_PASSWORD = Get-Secret 'HRIS_TLS_KEYSTORE_PASSWORD' 'Password of the server keystore (hris-server.p12)'
$env:HRIS_TRUSTSTORE_PASSWORD = 'hris-truststore'

$temp = Join-Path ([IO.Path]::GetTempPath()) ("hris-cert-" + [guid]::NewGuid())
New-Item -ItemType Directory $temp | Out-Null
try {
    if (Test-Path $caStore) {
        Write-Host "Reusing the existing CA in $caStore"
    } else {
        Write-Host 'Creating the HRIS CA (valid 10 years) ...'
        Invoke-Keytool @('-genkeypair', '-alias', 'hris-ca', '-keyalg', 'EC', '-groupname', 'secp384r1',
            '-sigalg', 'SHA384withECDSA', '-dname', "CN=HRIS Internal CA, O=$Organization",
            '-ext', 'bc:c=ca:true,pathlen:0', '-ext', 'ku:c=keyCertSign,cRLSign',
            '-validity', '3650', '-keystore', $caStore, '-storetype', 'PKCS12', '-storepass:env', 'HRIS_CA_PASSWORD')
    }
    Invoke-Keytool @('-exportcert', '-alias', 'hris-ca', '-keystore', $caStore, '-storepass:env', 'HRIS_CA_PASSWORD',
        '-rfc', '-file', $caCert)

    if (Test-Path $trustStore) { Remove-Item $trustStore }
    Invoke-Keytool @('-importcert', '-noprompt', '-alias', 'hris-ca', '-file', $caCert,
        '-keystore', $trustStore, '-storetype', 'PKCS12', '-storepass:env', 'HRIS_TRUSTSTORE_PASSWORD')

    if (Test-Path $serverStore) {
        $backup = "$serverStore.$(Get-Date -Format yyyyMMdd-HHmmss).old"
        Move-Item $serverStore $backup
        Write-Host "The old server keystore was renamed to $backup"
    }
    $san = @($HostName | ForEach-Object { "dns:$_" }) + @($IpAddress | ForEach-Object { "ip:$_" })
    $csr = Join-Path $temp 'server.csr'
    $signed = Join-Path $temp 'server.cer'
    $chain = Join-Path $temp 'chain.cer'

    Write-Host "Creating the server certificate for $($san -join ', ') (valid $ValidityDays days) ..."
    Invoke-Keytool @('-genkeypair', '-alias', 'hris-server', '-keyalg', 'EC', '-groupname', 'secp256r1',
        '-sigalg', 'SHA256withECDSA', '-dname', "CN=$($HostName[0]), O=$Organization",
        '-validity', "$ValidityDays", '-keystore', $serverStore, '-storetype', 'PKCS12',
        '-storepass:env', 'HRIS_TLS_KEYSTORE_PASSWORD')
    Invoke-Keytool @('-certreq', '-alias', 'hris-server', '-keystore', $serverStore,
        '-storepass:env', 'HRIS_TLS_KEYSTORE_PASSWORD', '-file', $csr)
    Invoke-Keytool @('-gencert', '-alias', 'hris-ca', '-keystore', $caStore, '-storepass:env', 'HRIS_CA_PASSWORD',
        '-sigalg', 'SHA384withECDSA', '-infile', $csr, '-outfile', $signed, '-rfc', '-validity', "$ValidityDays",
        '-ext', "san=$($san -join ',')", '-ext', 'ku:c=digitalSignature', '-ext', 'eku=serverAuth')
    Set-Content -Path $chain -Encoding ascii -Value ((Get-Content $signed -Raw) + (Get-Content $caCert -Raw))
    Invoke-Keytool @('-importcert', '-noprompt', '-alias', 'hris-server', '-file', $chain,
        '-keystore', $serverStore, '-storepass:env', 'HRIS_TLS_KEYSTORE_PASSWORD')
} finally {
    Remove-Item -Recurse -Force $temp -ErrorAction SilentlyContinue
    Remove-Item Env:\HRIS_CA_PASSWORD -ErrorAction SilentlyContinue
    Remove-Item Env:\HRIS_TRUSTSTORE_PASSWORD -ErrorAction SilentlyContinue
}

$expires = (Get-Date).AddDays($ValidityDays).ToString('yyyy-MM-dd')
Write-Host ''
Write-Host 'Done.'
Write-Host "  Server keystore : $serverStore  (set HRIS_TLS_KEYSTORE_PATH to this; expires about $expires)"
Write-Host "  For workstations: $trustStore  and  $caCert"
Write-Host "  CA private key  : $caStore  -> move to offline storage now; you need it to renew."
Write-Host "  Put a reminder in the calendar to renew before $expires."
