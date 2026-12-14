@echo off
setlocal
cd /d "%~dp0"
title GorHomeHub server install
if not "%GH_STAY%"=="1" (
    set GH_STAY=1
    cmd /k "%~f0"
    exit /b
)
echo Installing Python 3.12, virtual env, and server packages...
echo.
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0install-server.ps1"
set ERR=%ERRORLEVEL%
echo.
if not "%ERR%"=="0" (
    echo Server install failed. Exit code %ERR%.
) else (
    echo Server install finished.
)
echo.
echo This window stays open. Type exit to close.
exit /b %ERR%
