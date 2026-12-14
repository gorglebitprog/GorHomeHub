# GorHomeHub

Family home hub: Python FastAPI server and Android client.

## Development machine

Install these on the PC you use to build and run the project.

### Server

- **Python 3.12+** (venv + pip)
- Python packages (`server/requirements.txt`, installed into `server/.venv`):
  - FastAPI `0.115.6`
  - Uvicorn `[standard]` `0.34.0`
  - SQLAlchemy `2.0.36`
  - Jinja2 `3.1.4`
  - python-multipart `0.0.20`

### Android

- **JDK 17** (Gradle compile target)
- **Android SDK** with **API 36** (`compileSdk` / `targetSdk`; `minSdk` 26)
- **Android Studio** (or command-line SDK tools); SDK path in `android/local.properties`
- **Gradle 8.11.1** via the wrapper (`android/gradlew.bat`) — no global Gradle install needed
- Android Gradle Plugin `8.7.3`, Kotlin `2.0.21`
- App libraries (`android/app/build.gradle.kts`):
  - Jetpack Compose BOM `2024.10.01` (UI, Material 3, icons, tooling)
  - Activity Compose `1.9.3`
  - Lifecycle Compose / ViewModel Compose `2.8.7`
  - OkHttp `4.12.0`
  - Kotlinx Serialization JSON `1.7.3`

### Silent install (Windows)

Needs `winget`. JDK 17 may require an elevated PowerShell. Android Studio is not required.

```powershell
powershell -ExecutionPolicy Bypass -File .\scripts\install-server.ps1
powershell -ExecutionPolicy Bypass -File .\scripts\install-android.ps1
```

- `scripts\install-server.ps1` — Python 3.12 (if missing) + venv + packages from `server/requirements.txt`
- `scripts\install-android.ps1` — OpenJDK 17 (if missing), Android SDK API 36, Gradle wrapper + app libraries (`assembleDebug`). SDK only: add `-SkipBuild`

## Как запустить сервер

Нужен Python 3.12+. Если ещё нет папки `server\.venv`, один раз из корня репозитория:

```powershell
powershell -ExecutionPolicy Bypass -File .\scripts\install-server.ps1
```

Дальше сервер поднимается так:

1. Двойной клик по `start-server.bat` в корне репозитория. Окно консоли не остаётся: сервер сидит в трее. Двойной щелчок по значку открывает сайт, пункт «Остановить» выключает сервер. Лог: `server/data/server.log`.
2. Или в PowerShell:

```powershell
cd server
.\.venv\Scripts\python.exe -m uvicorn app.main:app --host 0.0.0.0 --port 8000
```

Не включай `--reload`: из‑за него uvicorn часто зависает.

В браузере:

- на этом компьютере: http://127.0.0.1:8000
- с телефона в том же Wi‑Fi: `http://<IP_компьютера>:8000` (IP смотри в `ipconfig`, обычно что-то вроде `192.168.100.189`)

Первый вход в веб создаёт администратора (логин от 2 символов, пароль от 4). Если сервер запущен из `start-server.bat`, остановите его пунктом «Остановить» у значка в трее. Если из PowerShell — **Ctrl+C**.

Проверка, что жив: http://127.0.0.1:8000/health  
База SQLite: `server/data/gorhomehub.db` (создаётся при первом старте). Недостающие таблицы и колонки сервер добавляет сам, старые строки не трогает.

## Android

Debug APK after `cd android` and `gradlew.bat assembleDebug`:

`android/app/build/outputs/apk/debug/app-debug.apk`

On the phone, allow install from files, then open the app. Server URL default: `http://192.168.100.189:8000`. Phone and PC must be on the same Wi‑Fi. Login is the same `users` login/password as the web UI.
