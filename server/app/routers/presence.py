import logging

from fastapi import APIRouter, Depends
from pydantic import BaseModel
from sqlalchemy import func
from sqlalchemy.orm import Session

from app.db import get_db
from app.hotspot import normalize_mac
from app.models import ArrivalEvent, PresenceMemberState, User
from app.router_clients import fetch_hotspot_hosts
from app.settings_store import get_router_config, presence_enabled

log = logging.getLogger("gorhomehub.presence")
router = APIRouter(prefix="/presence", tags=["presence"])
FEED_PAGE = 50


def _page_last_id(rows: list, table_max: int) -> int:
    if len(rows) >= FEED_PAGE:
        return int(rows[-1].id)
    return int(table_max or 0)


class MemberPresence(BaseModel):
    user_id: int
    display_name: str
    wifi_mac: str | None
    home: bool
    ip: str | None = None


class UnknownHost(BaseModel):
    mac: str
    name: str
    ip: str
    active: bool


class PresenceOut(BaseModel):
    enabled: bool = True
    router_ok: bool
    error: str | None = None
    members: list[MemberPresence]
    unknown_hosts: list[UnknownHost]


class ArrivalOut(BaseModel):
    id: int
    user_id: int
    display_name: str
    created_at: str


class ArrivalsOut(BaseModel):
    items: list[ArrivalOut]
    last_id: int


@router.get("", response_model=PresenceOut)
def presence(db: Session = Depends(get_db)) -> PresenceOut:
    return snapshot_presence(db)


@router.get("/arrivals", response_model=ArrivalsOut)
def list_arrivals(after_id: int = 0, db: Session = Depends(get_db)) -> ArrivalsOut:
    if not presence_enabled(db):
        last = db.query(func.max(ArrivalEvent.id)).scalar() or 0
        return ArrivalsOut(items=[], last_id=int(last))
    rows = (
        db.query(ArrivalEvent)
        .filter(ArrivalEvent.id > after_id)
        .order_by(ArrivalEvent.id)
        .limit(FEED_PAGE)
        .all()
    )
    last = _page_last_id(rows, db.query(func.max(ArrivalEvent.id)).scalar() or 0)
    return ArrivalsOut(
        items=[
            ArrivalOut(
                id=row.id,
                user_id=row.user_id,
                display_name=row.display_name,
                created_at=row.created_at.isoformat(),
            )
            for row in rows
        ],
        last_id=int(last),
    )


def snapshot_presence(db: Session) -> PresenceOut:
    if not presence_enabled(db):
        return PresenceOut(enabled=False, router_ok=False, members=[], unknown_hosts=[])
    result = _read_router(db)
    if result.router_ok:
        _record_arrivals(db, result.members)
    return result


def _away_members(people: list[User], error: str) -> PresenceOut:
    return PresenceOut(
        router_ok=False,
        error=error,
        members=[
            MemberPresence(
                user_id=person.id,
                display_name=person.display_name,
                wifi_mac=person.wifi_mac,
                home=False,
            )
            for person in people
        ],
        unknown_hosts=[],
    )


def _read_router(db: Session) -> PresenceOut:
    people = db.query(User).order_by(User.id).all()
    cfg = get_router_config(db)
    url, login, password, kind = cfg["url"], cfg["login"], cfg["password"], cfg["kind"]
    if not url:
        return _away_members(people, "Роутер не настроен. Укажите адрес во вкладке Настройки.")
    try:
        hosts = fetch_hotspot_hosts(url, login, password, kind)
    except Exception as err:
        return _away_members(people, str(err))

    by_mac = {normalize_mac(h.mac): h for h in hosts}
    mapped = {normalize_mac(p.wifi_mac) for p in people if p.wifi_mac}
    members = []
    for person in people:
        mac = normalize_mac(person.wifi_mac)
        host = by_mac.get(mac) if mac else None
        members.append(
            MemberPresence(
                user_id=person.id,
                display_name=person.display_name,
                wifi_mac=person.wifi_mac,
                home=bool(host and host.active),
                ip=host.ip if host else None,
            )
        )
    unknown = [
        UnknownHost(mac=host.mac, name=host.name, ip=host.ip, active=host.active)
        for host in hosts
        if host.active and normalize_mac(host.mac) not in mapped
    ]
    return PresenceOut(router_ok=True, members=members, unknown_hosts=unknown)


def _record_arrivals(db: Session, members: list[MemberPresence]) -> None:
    for member in members:
        row = db.get(PresenceMemberState, member.user_id)
        if row is None:
            db.add(PresenceMemberState(user_id=member.user_id, home=member.home))
            continue
        if member.home and not row.home:
            db.add(ArrivalEvent(user_id=member.user_id, display_name=member.display_name))
            log.info("arrival %s", member.display_name)
        row.home = member.home
    db.commit()
