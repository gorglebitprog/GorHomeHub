from fastapi import APIRouter, Depends, Request
from pydantic import BaseModel, Field
from sqlalchemy.orm import Session

from app.auth import require_admin, require_user
from app.db import get_db
from app.settings_store import get_router_config, presence_enabled, set_presence_enabled, set_setting

router = APIRouter(prefix="/setup", tags=["setup"])


class RouterOut(BaseModel):
    kind: str
    url: str
    login: str


class RouterIn(BaseModel):
    kind: str = "auto"
    url: str = ""
    login: str = ""
    password: str = Field(default="", max_length=200)


class PresenceSetupOut(BaseModel):
    enabled: bool


class PresenceSetupIn(BaseModel):
    enabled: bool


@router.get("/router", response_model=RouterOut)
def read_router(request: Request, db: Session = Depends(get_db)) -> RouterOut:
    require_admin(request, db)
    cfg = get_router_config(db)
    return RouterOut(kind=cfg["kind"], url=cfg["url"], login=cfg["login"])


@router.put("/router", response_model=RouterOut)
def write_router(body: RouterIn, request: Request, db: Session = Depends(get_db)) -> RouterOut:
    require_admin(request, db)
    kind = body.kind.strip().lower()
    if kind not in {"auto", "tenda", "keenetic"}:
        kind = "auto"
    set_setting(db, "router_type", kind)
    set_setting(db, "router_url", body.url.strip())
    set_setting(db, "router_login", body.login.strip())
    if body.password.strip():
        set_setting(db, "router_password", body.password.strip())
    cfg = get_router_config(db)
    return RouterOut(kind=cfg["kind"], url=cfg["url"], login=cfg["login"])


@router.get("/presence", response_model=PresenceSetupOut)
def read_presence(request: Request, db: Session = Depends(get_db)) -> PresenceSetupOut:
    require_user(request, db)
    return PresenceSetupOut(enabled=presence_enabled(db))


@router.put("/presence", response_model=PresenceSetupOut)
def write_presence(body: PresenceSetupIn, request: Request, db: Session = Depends(get_db)) -> PresenceSetupOut:
    require_admin(request, db)
    set_presence_enabled(db, body.enabled)
    return PresenceSetupOut(enabled=presence_enabled(db))
