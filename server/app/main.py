import asyncio
import logging
from contextlib import asynccontextmanager
from pathlib import Path

from fastapi import FastAPI, Request
from fastapi.responses import JSONResponse, RedirectResponse
from fastapi.staticfiles import StaticFiles

from app.auth import is_public_path, user_from_request, wants_json
from app.db import SessionLocal
from app.schema import apply_schema
from app.routers import apk, auth, events, households, presence, roles, setup, task_types, tasks, users
from app.routers.presence import snapshot_presence
from app.settings_store import presence_enabled
from app.tailscale import tailscale_ipv4
from app import web
from app.seed import seed_defaults

log = logging.getLogger("gorhomehub")


@asynccontextmanager
async def lifespan(_app: FastAPI):
    apply_schema()
    db = SessionLocal()
    try:
        seed_defaults(db)
    finally:
        db.close()
    watch = asyncio.create_task(_watch_presence())
    yield
    watch.cancel()
    await asyncio.gather(watch, return_exceptions=True)


async def _watch_presence() -> None:
    await asyncio.sleep(3)
    while True:
        try:
            await asyncio.to_thread(_poll_presence)
        except Exception:
            log.exception("presence watch failed")
        await asyncio.sleep(5)


def _poll_presence() -> None:
    db = SessionLocal()
    try:
        if presence_enabled(db):
            snapshot_presence(db)
    finally:
        db.close()


app = FastAPI(
    title="GorHomeHub",
    version="0.1.0",
    description="Home server for family tasks and later extras.",
    lifespan=lifespan,
)

@app.middleware("http")
async def login_gate(request: Request, call_next):
    if is_public_path(request.url.path):
        return await call_next(request)
    db = SessionLocal()
    try:
        user = user_from_request(request, db)
    finally:
        db.close()
    if user is None:
        if wants_json(request):
            return JSONResponse({"detail": "Not authenticated"}, status_code=401)
        return RedirectResponse("/login", status_code=303)
    request.state.user = user
    return await call_next(request)


app.mount("/static", StaticFiles(directory=Path("app/static")), name="static")
app.include_router(web.router)
app.include_router(auth.router)
app.include_router(households.router)
app.include_router(users.router)
app.include_router(roles.router)
app.include_router(setup.router)
app.include_router(task_types.router)
app.include_router(tasks.router)
app.include_router(events.router)
app.include_router(presence.router)
app.include_router(apk.router)


@app.get("/health")
def health() -> dict[str, str]:
    return {"status": "ok"}


@app.get("/status")
def status() -> dict[str, str | bool | None]:
    ip = tailscale_ipv4()
    db = SessionLocal()
    try:
        enabled = presence_enabled(db)
    finally:
        db.close()
    return {
        "status": "ok",
        "tailscale_ipv4": ip,
        "tailscale_url": f"http://{ip}:8000" if ip else None,
        "presence_enabled": enabled,
    }
