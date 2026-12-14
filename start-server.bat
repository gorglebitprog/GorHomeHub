@echo off
setlocal
cd /d "%~dp0"

if not exist "server\.venv\Scripts\python.exe" (
    echo Virtual env not found.
    echo Create it once:
    echo   python -m venv server\.venv
    echo   server\.venv\Scripts\python.exe -m pip install -r server\requirements.txt
    pause
    exit /b 1
)

echo Open in browser: http://127.0.0.1:8000
echo.
echo Stop: Ctrl+C
echo.

cd server
".venv\Scripts\python.exe" -m uvicorn app.main:app --host 0.0.0.0 --port 8000
echo.
pause
