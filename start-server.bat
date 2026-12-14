@echo off
setlocal
cd /d "%~dp0"

if not exist "server\.venv\Scripts\python.exe" (
    echo Virtual env not found. Running install-server.ps1 ...
    echo.
    powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0scripts\install-server.ps1" -NoPause
    if errorlevel 1 (
        echo.
        echo Server install failed.
        pause
        exit /b 1
    )
)

start "GorHomeHub" powershell -NoProfile -STA -ExecutionPolicy Bypass -File "%~dp0scripts\server-tray.ps1"
exit /b 0
