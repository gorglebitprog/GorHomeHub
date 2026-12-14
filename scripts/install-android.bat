@echo off
setlocal
cd /d "%~dp0"
title GorHomeHub Android install
if not "%GH_STAY%"=="1" (
    set GH_STAY=1
    cmd /k "%~f0" %*
    exit /b
)
echo Installing JDK 17, Android SDK, and app libraries...
echo.
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0install-android.ps1" %*
set ERR=%ERRORLEVEL%
echo.
if not "%ERR%"=="0" (
    echo Android install failed. Exit code %ERR%.
) else (
    echo Android install finished.
)
echo.
echo This window stays open. Type exit to close.
exit /b %ERR%
