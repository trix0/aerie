<#
  Tasker - one-step setup for Windows.

  Installs JetBrains Runtime 21 (JBR SDK), sets JAVA_HOME, unpacks the project if needed,
  then builds and starts Tasker.

  Run from PowerShell in the folder that holds this script (and tasker-prototype.zip if you have not unzipped it):
      powershell -ExecutionPolicy Bypass -File .\install-tasker.ps1

  Options:
      -ProjectZip <path>   Path to tasker-prototype.zip (default: next to this script, or in Downloads)
      -InstallDir <path>   Where to unpack the project (default: %USERPROFILE%\dev)
      -InstallPwsh         Also install PowerShell 7 via winget (terminals use it when present)
      -NoRun               Set everything up and build, but do not start the app
#>
param(
    [string]$ProjectZip = "",
    [string]$InstallDir = (Join-Path $env:USERPROFILE "dev"),
    [switch]$InstallPwsh,
    [switch]$NoRun
)

$ErrorActionPreference = "Stop"
$ProgressPreference = "SilentlyContinue"   # makes Invoke-WebRequest much faster
[Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12

function Step($text) { Write-Host ""; Write-Host "==> $text" -ForegroundColor Cyan }
function Ok($text)   { Write-Host "    $text" -ForegroundColor Green }
function Info($text) { Write-Host "    $text" }

$scriptDir = if ($PSScriptRoot) { $PSScriptRoot } else { (Get-Location).Path }
$jbrRoot = Join-Path $env:LOCALAPPDATA "Programs\JetBrainsRuntime"

# ---------------------------------------------------------------- 1. JetBrains Runtime 21
Step "JetBrains Runtime 21"

function Find-Jbr {
    if (-not (Test-Path $jbrRoot)) { return $null }
    $java = Get-ChildItem -Path $jbrRoot -Recurse -Filter java.exe -ErrorAction SilentlyContinue |
        Where-Object { $_.FullName -match 'jbrsdk[a-z_]*-21' -and $_.Directory.Name -eq "bin" } |
        Select-Object -First 1
    if ($java) { return $java.Directory.Parent.FullName }
    return $null
}

$jbrHome = Find-Jbr
if ($jbrHome) {
    Ok "Already installed: $jbrHome"
} else {
    Info "Looking up the latest JBR SDK 21 for Windows x64..."
    $api = "https://api.foojay.io/disco/v3.0/packages?version=21&distribution=jetbrains&operating_system=windows" +
           "&architecture=x64&package_type=jdk&release_status=ga&latest=available"
    $response = Invoke-RestMethod -Uri $api -Headers @{ "User-Agent" = "tasker-setup" }
    $packages = if ($response.result) { $response.result } else { $response }
    # tar.exe (built into Windows 10+) unpacks both formats; prefer zip.
    $packages = @($packages | Where-Object { $_.filename -match '\.(zip|tar\.gz)$' } |
        Sort-Object { if ($_.filename -like '*.zip') { 0 } else { 1 } })

    # Prefer the plain SDK build (not the JCEF, fastdebug or freetype variants).
    $pkg = $packages | Where-Object { $_.filename -match '^jbrsdk-21' -and $_.filename -notmatch 'jcef|fastdebug|_ft|-ft' } |
        Select-Object -First 1
    # Fall back to the JCEF build (same JDK plus an embedded browser; larger download).
    if (-not $pkg) { $pkg = $packages | Where-Object { $_.filename -match '^jbrsdk' -and $_.filename -notmatch 'fastdebug' } | Select-Object -First 1 }
    if (-not $pkg) { throw "Could not find a JBR SDK 21 download. Get it manually from https://github.com/JetBrains/JetBrainsRuntime/releases" }

    $zip = Join-Path $env:TEMP $pkg.filename
    Info "Downloading $($pkg.filename) ($([math]::Round($pkg.size / 1MB)) MB)..."
    Invoke-WebRequest -Uri $pkg.links.pkg_download_redirect -OutFile $zip -UseBasicParsing

    Info "Unpacking to $jbrRoot ..."
    New-Item -ItemType Directory -Force -Path $jbrRoot | Out-Null
    if (Get-Command tar.exe -ErrorAction SilentlyContinue) {
        tar.exe -xf $zip -C $jbrRoot
    } else {
        Expand-Archive -Path $zip -DestinationPath $jbrRoot -Force
    }
    Remove-Item $zip -Force

    $jbrHome = Find-Jbr
    if (-not $jbrHome) { throw "JBR was downloaded but java.exe was not found under $jbrRoot" }
    Ok "Installed: $jbrHome"
}

# JAVA_HOME for this session and for future terminals / IntelliJ.
$env:JAVA_HOME = $jbrHome
$env:Path = (Join-Path $jbrHome "bin") + ";" + $env:Path
[Environment]::SetEnvironmentVariable("JAVA_HOME", $jbrHome, "User")
Ok "JAVA_HOME set to $jbrHome"
# java -version prints to stderr; run it through cmd so Windows PowerShell does not treat that as an error.
cmd.exe /c "`"$(Join-Path $jbrHome 'bin\java.exe')`" -version 2>&1" | ForEach-Object { Info "$_" }

# ---------------------------------------------------------------- 2. PowerShell 7 (optional)
if ($InstallPwsh) {
    Step "PowerShell 7"
    if (Get-Command pwsh.exe -ErrorAction SilentlyContinue) {
        Ok "Already installed"
    } elseif (Get-Command winget.exe -ErrorAction SilentlyContinue) {
        winget install --id Microsoft.PowerShell --source winget --accept-package-agreements --accept-source-agreements
    } else {
        Info "winget not found - install PowerShell 7 from https://aka.ms/powershell (optional)"
    }
}

# ---------------------------------------------------------------- 3. Project
Step "Tasker project"

if (Test-Path (Join-Path $scriptDir "build.gradle.kts")) {
    $project = $scriptDir
    Ok "Using $project"
} else {
    if (-not $ProjectZip) {
        $candidates = @(
            (Join-Path $scriptDir "tasker-prototype.zip"),
            (Join-Path $env:USERPROFILE "Downloads\tasker-prototype.zip")
        )
        $ProjectZip = $candidates | Where-Object { Test-Path $_ } | Select-Object -First 1
    }
    if (-not $ProjectZip -or -not (Test-Path $ProjectZip)) {
        throw "tasker-prototype.zip not found. Put it next to this script or pass -ProjectZip <path>."
    }
    $project = Join-Path $InstallDir "tasker"
    if (Test-Path (Join-Path $project "build.gradle.kts")) {
        Ok "Already unpacked at $project"
    } else {
        Info "Unpacking $ProjectZip to $InstallDir ..."
        New-Item -ItemType Directory -Force -Path $InstallDir | Out-Null
        Expand-Archive -Path $ProjectZip -DestinationPath $InstallDir -Force
        Ok "Unpacked to $project"
    }
}
if ($project -match "OneDrive") {
    Write-Host "    Note: the project is inside OneDrive. If the build fails with locked files, use -InstallDir C:\dev" -ForegroundColor Yellow
}

# ---------------------------------------------------------------- 4. Build and run
Set-Location $project
# From here on we run native tools (Gradle) that write progress to stderr; that is not an error.
$ErrorActionPreference = "Continue"

Step "Building (first time downloads Gradle and libraries - a few minutes)"
& .\gradlew.bat --no-daemon build -x test
if ($LASTEXITCODE -ne 0) {
    Write-Host ""
    Write-Host "Build failed. Copy the red error lines above and send them to Claude." -ForegroundColor Red
    exit 1
}
Ok "Build succeeded"

if ($NoRun) {
    Step "Done"
    Info "Start Tasker later with:  cd `"$project`"; .\gradlew.bat run"
    exit 0
}

Step "Starting Tasker"
Info "Close the Tasker window to return here. Next time just run:  cd `"$project`"; .\gradlew.bat run"
& .\gradlew.bat run
