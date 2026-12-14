# JDK 17, Android SDK (API 36), Gradle wrapper + app libraries
# Double-click scripts\install-android.bat (Windows does not run .ps1 by double-click).
# Or: powershell -ExecutionPolicy Bypass -File .\scripts\install-android.ps1
# Optional: -SkipBuild  (SDK/JDK only, skip Gradle download)

param(
    [switch]$SkipBuild,
    [switch]$NoPause
)

$ErrorActionPreference = "Stop"
# winget and sdkmanager write progress to stderr; do not turn that into a terminating error.
$PSNativeCommandUseErrorActionPreference = $false
$Root = Split-Path -Parent $PSScriptRoot
$AndroidDir = Join-Path $Root "android"
$SdkRoot = Join-Path $env:LOCALAPPDATA "Android\Sdk"
$CmdlineToolsZip = "https://dl.google.com/android/repository/commandlinetools-win-14742923_latest.zip"

function Wait-BeforeClose {
    if ($NoPause) { return }
    # install-android.bat keeps the window via cmd /k
    if ($env:GH_STAY -eq "1") { return }
    if ([Console]::IsInputRedirected) { return }
    Write-Host ""
    Write-Host "Press Enter to close..."
    try { $null = Read-Host } catch {}
}

trap {
    if ($script:InTrap) { break }
    $script:InTrap = $true
    Write-Host ""
    Write-Host $_.Exception.Message -ForegroundColor Red
    Wait-BeforeClose
    exit 1
}

function Update-SessionPath {
    $machine = [Environment]::GetEnvironmentVariable("Path", "Machine")
    $user = [Environment]::GetEnvironmentVariable("Path", "User")
    $env:Path = "$machine;$user"
}

function Install-WingetPackage([string]$Id) {
    $winget = Get-Command winget -ErrorAction SilentlyContinue
    if (-not $winget) {
        throw "winget not found. Install JDK 17 manually, then re-run."
    }
    # --source winget skips the Microsoft Store agreement prompt, which blocks a non-interactive window.
    & $winget.Source install --id $Id -e --source winget --disable-interactivity --accept-package-agreements --accept-source-agreements
    $code = $LASTEXITCODE
    if ($code -ne 0 -and $code -ne -1978335189 -and $code -ne -1978335135) {
        throw "winget install $Id failed (exit $code). Try an elevated PowerShell."
    }
}

function Get-Jdk17Home {
    $jbr = "C:\Program Files\Android\Android Studio\jbr"
    if (Test-Path -LiteralPath (Join-Path $jbr "bin\java.exe")) { return $jbr }

    $dirs = @()
    foreach ($pattern in @(
            "C:\Program Files\Microsoft\jdk-17*",
            "C:\Program Files\Eclipse Adoptium\jdk-17*",
            "C:\Program Files\Java\jdk-17*"
        )) {
        $dirs += Get-Item -Path $pattern -ErrorAction SilentlyContinue
    }
    foreach ($d in $dirs) {
        $java = Join-Path $d.FullName "bin\java.exe"
        if (Test-Path -LiteralPath $java) { return $d.FullName }
    }

    if ($env:JAVA_HOME -and (Test-Path -LiteralPath (Join-Path $env:JAVA_HOME "bin\java.exe"))) {
        return $env:JAVA_HOME
    }
    return $null
}

function Set-GradleJavaHome([string]$JavaHome) {
    $props = Join-Path $AndroidDir "gradle.properties"
    $escaped = ($JavaHome -replace "\\", "/")
    $line = "org.gradle.java.home=$escaped"
    $content = @()
    if (Test-Path -LiteralPath $props) {
        $content = Get-Content -LiteralPath $props
    }
    $written = $false
    $out = foreach ($row in $content) {
        if ($row -match '^\s*org\.gradle\.java\.home\s*=') {
            $written = $true
            $line
        } else {
            $row
        }
    }
    if (-not $written) { $out += $line }
    # UTF-8 without BOM. A BOM hides the first line, so Gradle ignores org.gradle.jvmargs.
    $utf8 = New-Object System.Text.UTF8Encoding $false
    [System.IO.File]::WriteAllLines($props, @($out), $utf8)
}

function Set-UserEnv([string]$Name, [string]$Value) {
    [Environment]::SetEnvironmentVariable($Name, $Value, "User")
    Set-Item -Path "Env:$Name" -Value $Value
}

function Add-UserPath([string]$Dir) {
    $user = [Environment]::GetEnvironmentVariable("Path", "User")
    if (-not $user) { $user = "" }
    $parts = $user -split ";" | Where-Object { $_ }
    if ($parts -contains $Dir) { return }
    [Environment]::SetEnvironmentVariable("Path", ($parts + $Dir) -join ";", "User")
    $env:Path = "$env:Path;$Dir"
}

if (-not (Test-Path -LiteralPath (Join-Path $AndroidDir "gradlew.bat"))) {
    throw "Missing android\gradlew.bat"
}

$javaHome = Get-Jdk17Home
if (-not $javaHome) {
    Write-Host "Installing Microsoft OpenJDK 17 (silent)..."
    Install-WingetPackage "Microsoft.OpenJDK.17"
    Update-SessionPath
    $javaHome = Get-Jdk17Home
}
if (-not $javaHome) {
    throw "JDK 17 not found after install. Open a new elevated terminal and re-run."
}

$env:JAVA_HOME = $javaHome
Set-UserEnv "JAVA_HOME" $javaHome
Set-GradleJavaHome $javaHome
Write-Host "JAVA_HOME=$javaHome"

$sdkManager = Join-Path $SdkRoot "cmdline-tools\latest\bin\sdkmanager.bat"
if (-not (Test-Path -LiteralPath $sdkManager)) {
    Write-Host "Downloading Android command-line tools..."
    $tmp = Join-Path $env:TEMP "gorhomehub-cmdline-tools"
    if (Test-Path -LiteralPath $tmp) { Remove-Item -LiteralPath $tmp -Recurse -Force }
    New-Item -ItemType Directory -Path $tmp | Out-Null
    $zip = Join-Path $tmp "cmdline-tools.zip"
    Invoke-WebRequest -Uri $CmdlineToolsZip -OutFile $zip -UseBasicParsing
    Expand-Archive -LiteralPath $zip -DestinationPath (Join-Path $tmp "extracted") -Force
    $latest = Join-Path $SdkRoot "cmdline-tools\latest"
    New-Item -ItemType Directory -Path $latest -Force | Out-Null
    $extractedRoot = Join-Path $tmp "extracted\cmdline-tools"
    if (-not (Test-Path -LiteralPath $extractedRoot)) {
        throw "Unexpected cmdline-tools zip layout."
    }
    Copy-Item -Path (Join-Path $extractedRoot "*") -Destination $latest -Recurse -Force
    $sdkManager = Join-Path $latest "bin\sdkmanager.bat"
    if (-not (Test-Path -LiteralPath $sdkManager)) {
        throw "sdkmanager.bat missing after extract."
    }
}

Set-UserEnv "ANDROID_HOME" $SdkRoot
Set-UserEnv "ANDROID_SDK_ROOT" $SdkRoot
Add-UserPath (Join-Path $SdkRoot "platform-tools")
Add-UserPath (Join-Path $SdkRoot "cmdline-tools\latest\bin")

$localProps = Join-Path $AndroidDir "local.properties"
$sdkPosix = ($SdkRoot -replace "\\", "/")
Set-Content -LiteralPath $localProps -Value "sdk.dir=$sdkPosix" -Encoding ASCII

Write-Host "Accepting Android SDK licenses..."
1..80 | ForEach-Object { "y" } | & $sdkManager "--sdk_root=$SdkRoot" "--licenses" | Out-Host

Write-Host "Installing Android SDK packages (API 36)..."
& $sdkManager "--sdk_root=$SdkRoot" "--install" `
    "platform-tools" `
    "platforms;android-36" `
    "build-tools;35.0.0" | Out-Host
if ($LASTEXITCODE -ne 0) { throw "sdkmanager --install failed (exit $LASTEXITCODE)." }

if (-not $SkipBuild) {
    Write-Host "Downloading Gradle 8.11.1 and Android app libraries..."
    Push-Location $AndroidDir
    try {
        # cmd /c so gradlew.bat "exit /b" does not abort the parent install bat.
        & cmd.exe /c "gradlew.bat --stop"
        & cmd.exe /c "gradlew.bat --no-daemon help"
        if ($LASTEXITCODE -ne 0) { throw "gradlew help failed (exit $LASTEXITCODE)." }
        & cmd.exe /c "gradlew.bat --no-daemon assembleDebug"
        if ($LASTEXITCODE -ne 0) { throw "gradlew assembleDebug failed (exit $LASTEXITCODE)." }
    } finally {
        Pop-Location
    }
}

Write-Host "Android SDK: $SdkRoot"
Write-Host "Android libraries installed."
Wait-BeforeClose
