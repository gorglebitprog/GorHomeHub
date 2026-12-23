from sqlalchemy.orm import Session

from app.models import AppSetting

DEFAULT_ROUTER_URL = "http://192.168.100.1"


def get_setting(db: Session, key: str, default: str = "") -> str:
    row = db.get(AppSetting, key)
    if row is None or row.value is None:
        return default
    return row.value


def set_setting(db: Session, key: str, value: str) -> None:
    row = db.get(AppSetting, key)
    if row is None:
        db.add(AppSetting(key=key, value=value))
    else:
        row.value = value
    db.commit()


def get_router_config(db: Session) -> dict[str, str]:
    url = get_setting(db, "router_url") or get_setting(db, "keenetic_url", DEFAULT_ROUTER_URL)
    login = get_setting(db, "router_login") or get_setting(db, "keenetic_login", "admin")
    password = get_setting(db, "router_password") or get_setting(db, "keenetic_password")
    kind = get_setting(db, "router_type", "auto") or "auto"
    return {"url": url, "login": login, "password": password, "kind": kind}


def presence_enabled(db: Session) -> bool:
    return get_setting(db, "presence_enabled", "1") != "0"


def set_presence_enabled(db: Session, enabled: bool) -> None:
    set_setting(db, "presence_enabled", "1" if enabled else "0")
