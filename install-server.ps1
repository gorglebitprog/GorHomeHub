# Silent install: Python 3.12+ and server packages into server\.venv
# From repo root: powershell -ExecutionPolicy Bypass -File .\install-server.ps1

$ErrorActionPreference = "Stop"
$Root = $PSScriptRoot
$Req = Join-Path $Root "server\requirements.txt"
$Venv = Join-Path $Root "server\.venv"

function Update-SessionPath {
    $machine = [Environment]::GetEnvironmentVariable("Path", "Machine")
    $user = [Environment]::GetEnvironmentVariable("Path", "User")
    $env:Path = "$machine;$user"
}

function Test-PythonOk([string]$Exe) {
    if (-not $Exe -or -not (Test-Path -LiteralPath $Exe)) { return $false }
    try {
        & $Exe -c "import sys; raise SystemExit(0 if sys.version_info >= (3, 12) else 1)" | Out-Null
        return ($LASTEXITCODE -eq 0)
    } catch {
        return $false
    }
}

function Get-Python {
    $paths = @(
        "$env:LocalAppData\Programs\Python\Python314\python.exe",
        "$env:LocalAppData\Programs\Python\Python313\python.exe",
        "$env:LocalAppData\Programs\Python\Python312\python.exe",
        "C:\Program Files\Python314\python.exe",
        "C:\Program Files\Python313\python.exe",
        "C:\Program Files\Python312\python.exe"
    )
    foreach ($p in $paths) {
        if (Test-PythonOk $p) { return $p }
    }

    $py = Get-Command py -ErrorAction SilentlyContinue
    if ($py) {
        foreach ($ver in @("-3.14", "-3.13", "-3.12")) {
            try {
                $resolved = & $py.Source $ver -c "import sys; print(sys.executable)" 2>$null
                if ($LASTEXITCODE -eq 0 -and (Test-PythonOk $resolved)) { return $resolved.Trim() }
            } catch { }
        }
    }

    $python = Get-Command python -ErrorAction SilentlyContinue
    if ($python -and (Test-PythonOk $python.Source)) { return $python.Source }
    return $null
}

function Install-WingetPackage([string]$Id) {
    $winget = Get-Command winget -ErrorAction SilentlyContinue
    if (-not $winget) {
        throw "winget not found. Install Python 3.12+ from https://www.python.org/downloads/ then re-run."
    }
    & winget install --id $Id -e --silent --disable-interactivity --accept-package-agreements --accept-source-agreements | Out-Host
    $code = $LASTEXITCODE
    # 0 = installed, -1978335189 / -1978335135 = already installed
    if ($code -ne 0 -and $code -ne -1978335189 -and $code -ne -1978335135) {
        throw "winget install $Id failed (exit $code)."
    }
}

if (-not (Test-Path -LiteralPath $Req)) {
    throw "Missing $Req"
}

$python = Get-Python
if (-not $python) {
    Write-Host "Installing Python 3.12 (silent)..."
    Install-WingetPackage "Python.Python.3.12"
    Update-SessionPath
    $python = Get-Python
}
if (-not $python) {
    throw "Python 3.12+ not found on PATH after install. Open a new terminal and re-run."
}

Write-Host "Python: $python"
& $python -c "import sys; print(sys.version)"

if (-not (Test-Path -LiteralPath (Join-Path $Venv "Scripts\python.exe"))) {
    Write-Host "Creating venv $Venv"
    & $python -m venv $Venv
    if ($LASTEXITCODE -ne 0) { throw "venv create failed." }
}

$venvPy = Join-Path $Venv "Scripts\python.exe"
Write-Host "Installing server packages from requirements.txt..."
& $venvPy -m pip install --upgrade --quiet pip
if ($LASTEXITCODE -ne 0) { throw "pip upgrade failed." }
& $venvPy -m pip install --quiet -r $Req
if ($LASTEXITCODE -ne 0) { throw "pip install -r requirements.txt failed." }

Write-Host "Server libraries installed into $Venv"
