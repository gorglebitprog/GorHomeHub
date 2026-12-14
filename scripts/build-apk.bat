@echo off
setlocal EnableDelayedExpansion
cd /d "%~dp0"
title GorHomeHub APK
if not "%GH_STAY%"=="1" (
    set GH_STAY=1
    cmd /k "%~f0"
    exit /b
)

cd /d "%~dp0.."

if not exist "android\gradlew.bat" (
    echo android\gradlew.bat not found.
    echo This window stays open. Type exit to close.
    exit /b 1
)

set "JAVA_HOME="
for /f "usebackq tokens=1,* delims==" %%A in ("android\gradle.properties") do (
    if "%%A"=="org.gradle.java.home" set "JAVA_HOME=%%B"
)
if not defined JAVA_HOME (
    echo org.gradle.java.home is missing in android\gradle.properties.
    echo This window stays open. Type exit to close.
    exit /b 1
)
if not exist "%JAVA_HOME%\bin\java.exe" (
    echo JDK not found: %JAVA_HOME%
    echo Run scripts\install-android.bat, then try again.
    echo This window stays open. Type exit to close.
    exit /b 1
)

set "VFILE=android\version.properties"
set "CODE=1"
if exist "%VFILE%" (
    for /f "usebackq tokens=1,* delims==" %%A in ("%VFILE%") do (
        if /i "%%A"=="VERSION_CODE" set "CODE=%%B"
    )
)
set /a CODE+=1
> "%VFILE%" echo VERSION_CODE=!CODE!
>> "%VFILE%" echo VERSION_NAME=0.!CODE!.0

echo Building debug APK, version !CODE!...
echo.
cd android
call gradlew.bat --no-daemon assembleDebug
set ERR=%ERRORLEVEL%
cd /d "%~dp0.."
echo.
if not "%ERR%"=="0" (
    echo Build failed. Exit code %ERR%.
) else (
    if not exist "server\data\app" mkdir "server\data\app"
    copy /y "android\app\build\outputs\apk\debug\app-debug.apk" "server\data\app\gorhomehub.apk" >nul
    > "server\data\app\version.txt" echo version_code=!CODE!
    >> "server\data\app\version.txt" echo version_name=0.!CODE!.0
    echo APK:
    echo   %CD%\android\app\build\outputs\apk\debug\app-debug.apk
    echo Published for phones:
    echo   %CD%\server\data\app\gorhomehub.apk
    echo Version !CODE!
)
echo.
echo This window stays open. Type exit to close.
exit /b %ERR%
