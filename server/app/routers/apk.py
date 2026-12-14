from pathlib import Path

from fastapi import APIRouter, HTTPException
from fastapi.responses import FileResponse

router = APIRouter(prefix="/app", tags=["app"])

APP_DIR = Path(__file__).resolve().parents[2] / "data" / "app"
APK_NAME = "gorhomehub.apk"


def _published() -> tuple[Path, dict]:
    apk = APP_DIR / APK_NAME
    meta = APP_DIR / "version.txt"
    if not apk.is_file() or not meta.is_file():
        raise HTTPException(status_code=404, detail="Сборка ещё не выложена")
    data: dict[str, str] = {}
    for line in meta.read_text(encoding="utf-8-sig").splitlines():
        if "=" not in line:
            continue
        key, value = line.split("=", 1)
        data[key.strip()] = value.strip()
    try:
        code = int(data["version_code"])
    except (KeyError, ValueError):
        raise HTTPException(status_code=404, detail="Сборка ещё не выложена")
    return apk, {
        "version_code": code,
        "version_name": data.get("version_name", ""),
        "size": apk.stat().st_size,
    }


@router.get("/version")
def app_version() -> dict:
    _, info = _published()
    return info


@router.get("/gorhomehub.apk")
def app_apk() -> FileResponse:
    apk, _ = _published()
    return FileResponse(
        apk,
        media_type="application/vnd.android.package-archive",
        filename=APK_NAME,
    )
