<#
.SYNOPSIS
    Builds the three HRIS desktop applications for Windows workstations, each with its own Java runtime.

.DESCRIPTION
    Runs on the build PC, not on the workstations. Steps:
      1. Builds hris-contracts and hris-desktop with Maven, and runs their tests.
      2. Collects the desktop jar and its runtime libraries.
      3. Runs jpackage (part of JDK 21).

    The same code is packaged as three applications. Each opens only its own modules and lets in
    only its own roles (the server still checks every permission):
      HRIS-HR           "HRIS HR & Admin"   HR, Supervisor, Employee, Administrator
      HRIS-Timekeeping  "HRIS Timekeeping"  Timekeeping, Administrator
      HRIS-Payroll      "HRIS Payroll"      Payroll, Accounting, Administrator
    -App chooses one; the default builds all three.

    -Type app-image (default) makes a folder per application, e.g. "HRIS-Payroll", that runs without
    installing anything. Copy it to a workstation or a share, and start HRIS-Payroll.exe.

    -Type msi makes an installer per application, e.g. HRIS-Payroll-<version>.msi. jpackage needs the WiX Toolset 3.x
    (candle.exe and light.exe) on PATH for this. Get WiX from https://wixtoolset.org/.

    Output goes to hris-desktop\target\package\.

.EXAMPLE
    .\deploy\desktop\build-desktop-package.ps1
.EXAMPLE
    .\deploy\desktop\build-desktop-package.ps1 -Type msi -Version 1.0.0
.EXAMPLE
    .\deploy\desktop\build-desktop-package.ps1 -App Timekeeping
#>
[CmdletBinding()]
param(
    [ValidateSet('app-image', 'msi')]
    [string]$Type = 'app-image',

    # Which application to build.
    [ValidateSet('All', 'HR', 'Timekeeping', 'Payroll')]
    [string]$App = 'All',

    # Windows installer versions are numbers only: major.minor.build, each 0-255 / 0-255 / 0-65535.
    [ValidatePattern('^\d{1,3}\.\d{1,3}\.\d{1,5}$')]
    [string]$Version = '1.0.0',

    # JDK 21 that has jpackage. Defaults to JAVA_HOME.
    [string]$JdkHome = $env:JAVA_HOME,

    # Skips the unit tests. Use only to rebuild a package from code that was already tested.
    [switch]$SkipTests
)

$ErrorActionPreference = 'Stop'
Set-StrictMode -Version Latest

$repo = (Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path
$desktop = Join-Path $repo 'hris-desktop'
$work = Join-Path $desktop 'target\package'
$inputDir = Join-Path $work 'input'
$outputDir = Join-Path $work 'output'

if (-not $JdkHome -or -not (Test-Path (Join-Path $JdkHome 'bin\jpackage.exe'))) {
    throw "jpackage.exe not found. Set JAVA_HOME (or -JdkHome) to a JDK 21 folder."
}
$jpackage = Join-Path $JdkHome 'bin\jpackage.exe'
$env:JAVA_HOME = $JdkHome

if ($Type -eq 'msi') {
    if (-not (Get-Command candle.exe -ErrorAction SilentlyContinue) -or
        -not (Get-Command light.exe -ErrorAction SilentlyContinue)) {
        throw "An MSI needs the WiX Toolset 3.x (candle.exe and light.exe) on PATH. Install WiX, or build -Type app-image."
    }
}

Write-Host "Building hris-desktop ..."
$mavenArgs = @('-q', 'package', '-pl', 'hris-desktop', '-am')
if ($SkipTests) { $mavenArgs += '-DskipTests' }
Push-Location $repo
try {
    & (Join-Path $repo 'mvnw.cmd') @mavenArgs
    if ($LASTEXITCODE -ne 0) { throw "Maven build failed (exit code $LASTEXITCODE)." }

    if (Test-Path $work) { Remove-Item -Recurse -Force $work }
    New-Item -ItemType Directory -Force $inputDir, $outputDir | Out-Null

    & (Join-Path $repo 'mvnw.cmd') -q dependency:copy-dependencies -pl hris-desktop `
        -DincludeScope=runtime "-DoutputDirectory=$inputDir"
    if ($LASTEXITCODE -ne 0) { throw "Copying the runtime libraries failed (exit code $LASTEXITCODE)." }
} finally {
    Pop-Location
}

$jar = Get-ChildItem (Join-Path $desktop 'target') -Filter 'hris-desktop-*.jar' |
    Where-Object { $_.Name -notmatch '(sources|javadoc|tests)\.jar$' } | Select-Object -First 1
if (-not $jar) { throw "The hris-desktop jar was not built." }
Copy-Item $jar.FullName (Join-Path $inputDir 'hris-desktop.jar')

# Keep each upgrade UUID forever: Windows uses it to upgrade that application in place.
# HR keeps the UUID of the earlier single "HRIS" application.
$applications = @(
    @{ Key = 'HR'; Name = 'HRIS-HR'; Edition = 'HR'; Description = 'HRIS HR & Admin';
       UpgradeUuid = '6b0f3c52-8a4e-4d39-9a43-2f0d7c8e5a61' },
    @{ Key = 'Timekeeping'; Name = 'HRIS-Timekeeping'; Edition = 'TIMEKEEPING'; Description = 'HRIS Timekeeping';
       UpgradeUuid = '3d9a7e14-5b2c-4f86-a0d1-7c4e9b2f6a38' },
    @{ Key = 'Payroll'; Name = 'HRIS-Payroll'; Edition = 'PAYROLL'; Description = 'HRIS Payroll';
       UpgradeUuid = 'a5e8c2d7-1f4b-4e93-8b6a-2d0f7e9c4b15' }
) | Where-Object { $App -eq 'All' -or $_.Key -eq $App }

$icon = Join-Path $PSScriptRoot 'hris.ico'
foreach ($application in $applications) {
    $jpackageArgs = @(
        '--type', $Type,
        '--name', $application.Name,
        '--app-version', $Version,
        '--vendor', 'HRIS',
        '--description', $application.Description,
        '--input', $inputDir,
        '--main-jar', 'hris-desktop.jar',
        '--main-class', 'com.company.hris.desktop.app.Launcher',
        '--dest', $outputDir,
        '--java-options', '-Xmx1g',
        '--java-options', '-Dfile.encoding=UTF-8',
        '--java-options', "-Dhris.app=$($application.Edition)",
        '--jlink-options', '--strip-debug --no-man-pages --no-header-files'
    )
    if (Test-Path $icon) { $jpackageArgs += @('--icon', $icon) }

    if ($Type -eq 'msi') {
        $jpackageArgs += @(
            '--win-menu',
            '--win-menu-group', 'HRIS',
            '--win-shortcut',
            '--win-dir-chooser',
            '--win-upgrade-uuid', $application.UpgradeUuid
        )
    }

    Write-Host "Running jpackage ($Type) for $($application.Description) ..."
    & $jpackage @jpackageArgs
    if ($LASTEXITCODE -ne 0) { throw "jpackage failed for $($application.Name) (exit code $LASTEXITCODE)." }
}

Write-Host ""
Write-Host "Done. Output:"
Get-ChildItem $outputDir | ForEach-Object { Write-Host "  $($_.FullName)" }
