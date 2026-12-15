import calendar as calmod
import re
from datetime import date, datetime, timedelta
from urllib.parse import quote

from fastapi import APIRouter, Depends, Form, Request
from fastapi.responses import HTMLResponse, RedirectResponse, Response
from fastapi.templating import Jinja2Templates
from sqlalchemy import select
from sqlalchemy.exc import IntegrityError
from sqlalchemy.orm import Session, joinedload

from app.db import Base, DB_PATH, get_db

from app.auth import (
    COOKIE_MAX_AGE,
    COOKIE_NAME,
    can_see_family,
    drop_session,
    is_admin,
    issue_session,
    token_from_request,
)
from app.models import (
    task_visible,
    IMPORTANCE_LABELS,
    AuthSession,
    CalendarEvent,
    EventKind,
    Household,
    Role,
    Task,
    TaskImportance,
    TaskStatus,
    User,
    UserRole,
    importance_rank,
)
from app.hotspot import normalize_mac
from app.routers.events import to_out
from app.routers.tasks import change_task_status, clean_repeat, purge_archived_task, record_reminder, task_readable
from app.routers.presence import presence as load_presence
from app.settings_store import get_router_config, get_setting, set_setting
from app.tailscale import tailscale_ipv4
from app.security import hash_password, verify_password
from app.seed import seed_default_household

templates = Jinja2Templates(directory="app/templates")
router = APIRouter(tags=["web"])


def _ctx(
    request: Request,
    db: Session,
    tab: str,
    error: str | None = None,
    ok: str | None = None,
) -> dict:
    household = seed_default_household(db)
    households = db.query(Household).order_by(Household.id).all()
    people = db.query(User).order_by(User.id).all()
    tasks = (
        db.query(Task)
        .options(joinedload(Task.assignee))
        .order_by(Task.id)
        .all()
    )
    tasks.sort(key=lambda task: (importance_rank(task.importance), -task.id))
    viewer = getattr(request.state, "user", None)
    viewer_id = viewer.id if viewer is not None else None
    events = db.query(CalendarEvent).order_by(CalendarEvent.start_date, CalendarEvent.id).all()
    event_rows = [to_out(item) for item in events]
    ts_ip = tailscale_ipv4()
    current_user = getattr(request.state, "user", None)
    role_rows = db.query(Role).order_by(Role.title).all()
    admin = is_admin(current_user, db)
    if not admin:
        tasks = [task for task in tasks if task_visible(task.assignee_id, task.created_by_id, viewer_id)]
    return {
        "request": request,
        "tab": tab,
        "household": household,
        "households": households or [household],
        "people": people,
        "tasks": tasks,
        "events": event_rows,
        "error": error,
        "ok": ok,
        "roles": role_rows,
        "role_titles": {row.code: row.title for row in role_rows},
        "statuses": list(TaskStatus),
        "importances": list(TaskImportance),
        "importance_labels": IMPORTANCE_LABELS,
        "current_user": current_user,
        "is_admin": admin,
        "can_see_family": can_see_family(current_user, db),
        "db_path": str(DB_PATH),
        "tailscale_ipv4": ts_ip,
        "tailscale_url": f"http://{ts_ip}:8000" if ts_ip else "",
        "router": get_router_config(db) if admin else None,
        "router_types": [
            ("auto", "Авто"),
            ("tenda", "Tenda"),
            ("keenetic", "Keenetic"),
        ] if admin else [],
        "today": date.today(),
        "unknown_hosts": [],
    }


def _render(
    request: Request,
    db: Session,
    tab: str,
    error: str | None = None,
    ok: str | None = None,
) -> HTMLResponse:
    names = {
        "view": "view.html",
        "create": "create.html",
        "settings": "settings.html",
        "calendar": "calendar.html",
        "home": "home.html",
        "tasks": "tasks.html",
        "family": "family.html",
    }
    ctx = _ctx(request, db, tab, error, ok)
    if tab == "calendar":
        _fill_calendar(ctx, None, None)
    return templates.TemplateResponse(names[tab], ctx)


_RU_MONTHS = (
    "Январь",
    "Февраль",
    "Март",
    "Апрель",
    "Май",
    "Июнь",
    "Июль",
    "Август",
    "Сентябрь",
    "Октябрь",
    "Ноябрь",
    "Декабрь",
)
_RU_MONTHS_GEN = (
    "января",
    "февраля",
    "марта",
    "апреля",
    "мая",
    "июня",
    "июля",
    "августа",
    "сентября",
    "октября",
    "ноября",
    "декабря",
)
_RU_WEEKDAYS = ("Пн", "Вт", "Ср", "Чт", "Пт", "Сб", "Вс")


def _parse_month(ym: str | None, today: date) -> date:
    if ym:
        try:
            year_s, month_s = ym.split("-", 1)
            year, month = int(year_s), int(month_s)
            if 1970 <= year <= 2100 and 1 <= month <= 12:
                return date(year, month, 1)
        except ValueError:
            pass
    return date(today.year, today.month, 1)


_MONTHS_GEN = (
    "января",
    "февраля",
    "марта",
    "апреля",
    "мая",
    "июня",
    "июля",
    "августа",
    "сентября",
    "октября",
    "ноября",
    "декабря",
)
_WEEKDAYS = (
    "понедельник",
    "вторник",
    "среда",
    "четверг",
    "пятница",
    "суббота",
    "воскресенье",
)


def _short_day(day: date, today: date) -> str:
    if day == today:
        return "сегодня"
    if day == today + timedelta(days=1):
        return "завтра"
    if day < today:
        return "просрочено"
    return f"{day.day} {_MONTHS_GEN[day.month - 1]}"


def _next_birthday(events, today: date) -> dict | None:
    best = None
    for event in events:
        if event.kind != "birthday":
            continue
        start = event.start_date
        try:
            occ = start.replace(year=today.year)
        except ValueError:
            occ = date(today.year, 2, 28)
        if occ < today:
            try:
                occ = start.replace(year=today.year + 1)
            except ValueError:
                occ = date(today.year + 1, 2, 28)
        delta = (occ - today).days
        if best is None or delta < best[0]:
            best = (delta, event.title)
    if best is None:
        return None
    delta, title = best
    if delta == 0:
        when = "сегодня"
    elif delta == 1:
        when = "завтра"
    else:
        when = f"через {delta} дн."
    return {"title": title, "when": when}


def _board_payload(ctx: dict, presence) -> dict:
    today = date.today()
    now = datetime.now()
    open_tasks = [
        task
        for task in ctx["tasks"]
        if not task.archived and task.status not in {TaskStatus.done.value, TaskStatus.confirmed.value}
    ]
    open_tasks.sort(
        key=lambda task: (
            importance_rank(task.importance),
            task.due_at.date() if task.due_at is not None else date.max,
            -task.id,
        )
    )
    shown = []
    for task in open_tasks[:6]:
        bits = ["к проверке"] if task.status == TaskStatus.review.value else []
        bits.append(task.assignee.display_name if task.assignee is not None else "без исполнителя")
        if task.due_at is not None:
            bits.append(_short_day(task.due_at.date(), today))
        repeat = task.repeat_label()
        if repeat:
            bits.append(repeat)
        shown.append(
            {
                "title": task.title,
                "importance": task.importance,
                "meta": " · ".join(bits),
            }
        )
    members = sorted(presence.members, key=lambda member: (not member.home, member.display_name.lower()))
    return {
        "clock": now.strftime("%H:%M"),
        "weekday": _WEEKDAYS[today.weekday()],
        "date_line": f"{today.day} {_MONTHS_GEN[today.month - 1]}",
        "day_num": today.day,
        "tasks": shown,
        "task_more": max(0, len(open_tasks) - len(shown)),
        "events": [event for event in ctx["events"] if _event_covers(event, today) and event.kind != "birthday"],
        "birthday": _next_birthday(ctx["events"], today),
        "members": members,
        "home_count": sum(1 for member in members if member.home),
    }


def _shift_month(base: date, delta: int) -> date:
    month_index = base.month - 1 + delta
    year = base.year + month_index // 12
    month = month_index % 12 + 1
    return date(year, month, 1)


def _task_due_date(task) -> date | None:
    if task.archived or task.due_at is None:
        return None
    due = task.due_at
    return due.date() if isinstance(due, datetime) else due


def _task_segments(task, today: date) -> list[tuple[date, date]]:
    due = _task_due_date(task)
    if due is None:
        return []
    if due >= today:
        return [(today, due)]
    return [(today, today), (due, due)]


def _task_on_day(task, day: date, today: date) -> bool:
    return any(start <= day <= end for start, end in _task_segments(task, today))


def _ru_task_count(count: int) -> str:
    tail = count % 10
    hundred = count % 100
    if tail == 1 and hundred != 11:
        word = "задача"
    elif tail in (2, 3, 4) and hundred not in (12, 13, 14):
        word = "задачи"
    else:
        word = "задач"
    return f"{count} {word}"


def _rail_tone(due: date, day: date) -> str:
    left = (due - day).days
    if left <= 0:
        return "now"
    if left == 1:
        return "soon"
    if left <= 3:
        return "near"
    return "far"


def _task_marks(tasks, day: date, today: date) -> tuple[list[str], str]:
    order = {"now": 0, "soon": 1, "near": 2, "far": 3}
    tones: list[str] = []
    starting: list[str] = []
    for task in tasks:
        due = _task_due_date(task)
        if due is None:
            continue
        if any(start <= day <= end for start, end in _task_segments(task, today)):
            tones.append(_rail_tone(due, day))
        if any(start == day for start, end in _task_segments(task, today)):
            starting.append(task.title)
    tones.sort(key=lambda tone: order[tone])
    if len(starting) == 1:
        label = starting[0]
    elif starting:
        label = _ru_task_count(len(starting))
    else:
        label = ""
    return tones, label


def _event_covers(event, day: date) -> bool:
    start = event.start_date
    end = event.end_date or start
    if getattr(event, "yearly", False):
        try:
            occ = start.replace(year=day.year)
        except ValueError:
            return False
        last = occ
        if event.end_date is not None:
            last = occ + timedelta(days=(end - start).days)
        return occ <= day <= last
    return start <= day <= end


_EVENT_PASTELS = (
    "#f6d6d6",
    "#f6e3c4",
    "#f3efc2",
    "#d7efd4",
    "#d4e8f6",
    "#e4d8f6",
    "#f6d6ea",
    "#d8f0ea",
)


def _event_color(event_id: int) -> str:
    size = len(_EVENT_PASTELS)
    return _EVENT_PASTELS[event_id % size]


def _fill_calendar(ctx: dict, ym: str | None, day: str | None) -> dict:
    today = date.today()
    month_start = _parse_month(ym, today)
    year, month = month_start.year, month_start.month
    picked: date | None = None
    if day:
        try:
            picked = date.fromisoformat(day)
        except ValueError:
            picked = None
    if picked is None:
        picked = today if today.year == year and today.month == month else month_start

    weeks = []
    for week in calmod.Calendar(firstweekday=0).monthdatescalendar(year, month):
        days = []
        for cell in week:
            hits = [event for event in ctx["events"] if _event_covers(event, cell)]
            tones, label = _task_marks(ctx["tasks"], cell, today)
            days.append(
                {
                    "iso": cell.isoformat(),
                    "num": cell.day,
                    "in_month": cell.month == month,
                    "today": cell == today,
                    "picked": cell == picked,
                    "events": hits,
                    "event_color": _event_color(hits[0].id) if hits else "",
                    "rail_tones": tones,
                    "task_label": label,
                }
            )
        weeks.append(days)

    prev_m = _shift_month(month_start, -1)
    next_m = _shift_month(month_start, 1)
    ctx["cal_label"] = f"{_RU_MONTHS[month - 1]} {year}"
    ctx["cal_ym"] = f"{year:04d}-{month:02d}"
    ctx["cal_prev"] = f"{prev_m.year:04d}-{prev_m.month:02d}"
    ctx["cal_next"] = f"{next_m.year:04d}-{next_m.month:02d}"
    ctx["cal_weekdays"] = _RU_WEEKDAYS
    ctx["cal_weeks"] = weeks
    ctx["form_date"] = picked.isoformat()
    ctx["form_date_label"] = f"{picked.day} {_RU_MONTHS_GEN[picked.month - 1]} {picked.year}"
    ctx["day_events"] = [event for event in ctx["events"] if _event_covers(event, picked)]
    ctx["day_tasks"] = [task for task in ctx["tasks"] if _task_on_day(task, picked, today)]
    return ctx


def _me(request: Request) -> User:
    return request.state.user


def _require_admin_settings(request: Request, db: Session):
    if is_admin(_me(request), db):
        return None
    return _render(request, db, "settings", "Настройки роутера доступны только администратору")


def _deny_non_admin(request: Request, db: Session) -> RedirectResponse | None:
    if is_admin(_me(request), db):
        return None
    return RedirectResponse("/dela", status_code=303)


def _cell_text(column: str, value, row: dict) -> str:
    if value is None:
        return ""
    text = str(value)
    if column in {"password_hash", "token"} and len(text) > 12:
        return text[:12] + "…"
    if column == "value" and "password" in str(row.get("key") or "").lower():
        return "••••" if text else ""
    return text


def dump_tables(db: Session) -> list[dict]:
    tables = []
    for table in Base.metadata.sorted_tables:
        if table.name == "households":
            continue
        columns = [col.name for col in table.columns if col.name != "household_id"]
        order = table.c.id if "id" in table.c else (table.c.key if "key" in table.c else table.c[columns[0]])
        raw_rows = db.execute(select(table).order_by(order)).mappings().all()
        rows = []
        for raw in raw_rows:
            data = dict(raw)
            rows.append(
                {
                    "id": data.get("id"),
                    "cells": [_cell_text(col, data.get(col), data) for col in columns],
                }
            )
        tables.append({"name": table.name, "columns": columns, "rows": rows})
    return tables


def _edit(
    request: Request,
    db: Session,
    template: str,
    row,
    error: str | None = None,
) -> HTMLResponse:
    tab = "family" if "user" in template else "view"
    ctx = _ctx(request, db, tab, error)
    ctx["row"] = row
    if row.__class__.__name__ == "Task" and row.due_at:
        ctx["due_at_value"] = row.due_at.strftime("%Y-%m-%dT%H:%M")
    else:
        ctx["due_at_value"] = ""
    return templates.TemplateResponse(template, ctx)


def _set_session_cookie(response: Response, token: str) -> None:
    response.set_cookie(
        COOKIE_NAME,
        token,
        httponly=True,
        samesite="lax",
        max_age=COOKIE_MAX_AGE,
        path="/",
    )


@router.get("/login", response_class=HTMLResponse)
def login_page(request: Request, db: Session = Depends(get_db)):
    needs_setup = db.query(User).count() == 0
    return templates.TemplateResponse(
        "login.html",
        {
            "request": request,
            "error": None,
            "needs_setup": needs_setup,
        },
    )


@router.post("/login")
def login_form(
    request: Request,
    login: str = Form(""),
    password: str = Form(""),
    display_name: str = Form(""),
    db: Session = Depends(get_db),
):
    needs_setup = db.query(User).count() == 0
    if needs_setup:
        login = login.strip()
        display_name = display_name.strip() or login
        if len(login) < 2 or len(password) < 4:
            return templates.TemplateResponse(
                "login.html",
                {
                    "request": request,
                    "error": "Логин от 2 символов, пароль от 4",
                    "needs_setup": True,
                },
                status_code=400,
            )
        household = seed_default_household(db)
        user = User(
            household_id=household.id,
            login=login,
            display_name=display_name,
            role=UserRole.admin.value,
            password_hash=hash_password(password),
        )
        db.add(user)
        db.commit()
        db.refresh(user)
    else:
        user = db.query(User).filter(User.login == login.strip()).first()
        if user is None or not verify_password(password, user.password_hash):
            return templates.TemplateResponse(
                "login.html",
                {
                    "request": request,
                    "error": "Неверный логин или пароль",
                    "needs_setup": False,
                },
                status_code=401,
            )

    token = issue_session(db, user)
    dest = "/" if is_admin(user, db) else "/dela"
    response = RedirectResponse(dest, status_code=303)
    _set_session_cookie(response, token)
    return response


@router.post("/logout")
def logout_form(request: Request, db: Session = Depends(get_db)):
    drop_session(db, token_from_request(request))
    response = RedirectResponse("/login", status_code=303)
    response.delete_cookie(COOKIE_NAME, path="/")
    return response


@router.get("/", response_class=HTMLResponse)
def view_data(
    request: Request,
    error: str | None = None,
    ok: str | None = None,
    db: Session = Depends(get_db),
):
    denied = _deny_non_admin(request, db)
    if denied is not None:
        return denied
    ctx = _ctx(request, db, "view", error, ok)
    ctx["db_tables"] = dump_tables(db)
    return templates.TemplateResponse("view.html", ctx)


@router.get("/create", response_class=HTMLResponse)
def create_data():
    return RedirectResponse("/family", status_code=303)


@router.get("/family", response_class=HTMLResponse)
def family_page(
    request: Request,
    error: str | None = None,
    ok: str | None = None,
    db: Session = Depends(get_db),
):
    if not can_see_family(_me(request), db):
        return RedirectResponse("/dela", status_code=303)
    ctx = _ctx(request, db, "family", error, ok)
    if is_admin(_me(request), db):
        presence = load_presence(db)
        ctx["unknown_hosts"] = presence.unknown_hosts
    else:
        ctx["unknown_hosts"] = []
    return templates.TemplateResponse("family.html", ctx)


@router.post("/web/roles")
def add_role(
    request: Request,
    code: str = Form(),
    title: str = Form(),
    see_family: str = Form(""),
    db: Session = Depends(get_db),
):
    if not is_admin(_me(request), db):
        return RedirectResponse("/family", status_code=303)
    code = code.strip().lower()
    title = title.strip()
    if not re.fullmatch(r"[a-z][a-z0-9_]{0,19}", code):
        return _render(request, db, "family", "Код роли: латиница, цифры, подчёркивание")
    if not title:
        return _render(request, db, "family", "Нужно название роли")
    if db.get(Role, code) is not None:
        return _render(request, db, "family", "Такая роль уже есть")
    db.add(
        Role(
            code=code,
            title=title,
            admin=False,
            see_family=bool(see_family),
            system=False,
        )
    )
    db.commit()
    return RedirectResponse("/family?ok=Роль добавлена", status_code=303)


@router.post("/web/roles/{code}/delete")
def delete_role(code: str, request: Request, db: Session = Depends(get_db)):
    if not is_admin(_me(request), db):
        return RedirectResponse("/family", status_code=303)
    row = db.get(Role, code)
    if row is None:
        return RedirectResponse("/family?error=Роль не найдена", status_code=303)
    if row.system:
        return RedirectResponse("/family?error=Системную роль нельзя удалить", status_code=303)
    used = db.query(User).filter(User.role == code).count()
    if used:
        return RedirectResponse("/family?error=Роль назначена людям", status_code=303)
    db.delete(row)
    db.commit()
    return RedirectResponse("/family?ok=Роль удалена", status_code=303)


@router.get("/settings", response_class=HTMLResponse)
def settings_page(
    request: Request,
    error: str | None = None,
    ok: str | None = None,
    db: Session = Depends(get_db),
):
    return _render(request, db, "settings", error, ok)


@router.post("/web/settings/household")
def save_settings_household(
    request: Request,
    name: str = Form(),
    db: Session = Depends(get_db),
):
    household = seed_default_household(db)
    name = name.strip()
    if not name:
        return _render(request, db, "family", "Нужно название семьи")
    if not is_admin(_me(request), db):
        return _render(request, db, "family", "Менять название может только администратор")
    household.name = name
    db.commit()
    return RedirectResponse("/family?ok=Название семьи сохранено", status_code=303)


@router.post("/web/settings/account")
def save_settings_account(
    request: Request,
    display_name: str = Form(),
    login: str = Form(),
    password: str = Form(""),
    db: Session = Depends(get_db),
):
    user = db.get(User, _me(request).id)
    if user is None:
        return RedirectResponse("/login", status_code=303)
    login = login.strip()
    display_name = display_name.strip()
    if len(login) < 2 or not display_name:
        return _render(request, db, "settings", "Нужны имя и логин")
    if password and len(password) < 4:
        return _render(request, db, "settings", "Пароль — минимум 4 символа или пусто")
    user.login = login
    user.display_name = display_name
    if password:
        user.password_hash = hash_password(password)
    try:
        db.commit()
    except IntegrityError:
        db.rollback()
        return _render(request, db, "settings", "Такой login уже есть")
    return RedirectResponse("/settings?ok=Учётка сохранена", status_code=303)


@router.post("/web/users")
def add_user(
    request: Request,
    display_name: str = Form(),
    login: str = Form(),
    role: str = Form(),
    password: str = Form(),
    db: Session = Depends(get_db),
):
    if not is_admin(_me(request), db):
        return _render(request, db, "family", "Добавлять людей может только администратор")
    if db.get(Role, role) is None:
        return _render(request, db, "family", "Неизвестная роль")
    if len(password) < 4:
        return _render(request, db, "family", "Пароль — минимум 4 символа")
    household = seed_default_household(db)
    user = User(
        household_id=household.id,
        login=login.strip(),
        display_name=display_name.strip(),
        role=role,
        password_hash=hash_password(password),
        wifi_mac=None,
    )
    db.add(user)
    try:
        db.commit()
    except IntegrityError:
        db.rollback()
        return _render(request, db, "family", "Такой login уже есть")
    return RedirectResponse("/family?ok=Человек добавлен", status_code=303)


@router.post("/web/tasks")
def add_task(
    request: Request,
    title: str = Form(),
    assignee_id: str = Form(""),
    description: str = Form(""),
    status: str = Form(TaskStatus.open.value),
    due_at: str = Form(""),
    importance: str = Form(TaskImportance.normal.value),
    needs_control: str = Form(""),
    repeat_rule: str = Form(""),
    mon: str = Form(""),
    tue: str = Form(""),
    wed: str = Form(""),
    thu: str = Form(""),
    fri: str = Form(""),
    sat: str = Form(""),
    sun: str = Form(""),
    db: Session = Depends(get_db),
):
    title = title.strip()
    if not title:
        return RedirectResponse(_dela_back(request, error="Нужно название задачи"), status_code=303)
    if importance not in IMPORTANCE_LABELS:
        return RedirectResponse(_dela_back(request, error="Неизвестная важность"), status_code=303)
    household = seed_default_household(db)
    assigned = int(assignee_id) if assignee_id else None
    if assigned is not None:
        person = db.get(User, assigned)
        if person is None:
            return RedirectResponse(_dela_back(request, error="Такого человека нет"), status_code=303)
    if status not in {s.value for s in TaskStatus}:
        status = TaskStatus.open.value
    parsed_due = None
    if due_at.strip():
        try:
            parsed_due = datetime.fromisoformat(due_at)
        except ValueError:
            try:
                parsed_due = datetime.combine(date.fromisoformat(due_at), datetime.min.time())
            except ValueError:
                return RedirectResponse(_dela_back(request, error="Неправильная дата"), status_code=303)
    actor = getattr(request.state, "user", None)
    flags = (mon, tue, wed, thu, fri, sat, sun)
    repeat_days = ",".join(str(index) for index, flag in enumerate(flags, start=1) if flag == "1")
    rule, days = clean_repeat(repeat_rule, repeat_days)
    if repeat_rule.strip().lower() == "weekly" and not days:
        return RedirectResponse(_dela_back(request, error="Выберите дни повтора"), status_code=303)
    task = Task(
        household_id=household.id,
        title=title,
        description=description.strip() or None,
        assignee_id=assigned,
        created_by_id=actor.id if actor is not None else None,
        status=status,
        due_at=parsed_due,
        importance=importance,
        needs_control=needs_control == "1",
        repeat_rule=rule,
        repeat_days=days,
    )
    db.add(task)
    db.commit()
    return RedirectResponse(_dela_back(request, ok="Задача добавлена"), status_code=303)


@router.post("/web/tasks/{task_id}/status")
def set_task_status(
    task_id: int,
    request: Request,
    status: str = Form(),
    db: Session = Depends(get_db),
):
    task = db.get(Task, task_id)
    if task is None:
        return RedirectResponse(_dela_back(request, error="task не найден"), status_code=303)
    if status not in {s.value for s in TaskStatus}:
        return RedirectResponse(_dela_back(request, error="Неизвестный status"), status_code=303)
    actor = getattr(request.state, "user", None)
    error = change_task_status(db, task, actor, status)
    if error:
        return RedirectResponse(_dela_back(request, error=error), status_code=303)
    db.commit()
    return RedirectResponse(_dela_back(request, ok="Статус обновлён"), status_code=303)


@router.post("/web/tasks/{task_id}/remind")
def remind_task_web(task_id: int, request: Request, db: Session = Depends(get_db)):
    task = db.get(Task, task_id)
    if task is None:
        return RedirectResponse(_dela_back(request, error="task не найден"), status_code=303)
    actor = getattr(request.state, "user", None)
    if not task_readable(db, task, actor):
        return RedirectResponse(_dela_back(request, error="Эту задачу нельзя изменить"), status_code=303)
    result = record_reminder(
        db,
        task,
        actor.id if actor is not None else None,
        actor.display_name if actor is not None else "",
    )
    if isinstance(result, str):
        return RedirectResponse(_dela_back(request, error=result), status_code=303)
    return RedirectResponse(_dela_back(request, ok="Напоминание отправлено"), status_code=303)


@router.get("/edit/users/{user_id}", response_class=HTMLResponse)
def edit_user_page(user_id: int, request: Request, db: Session = Depends(get_db)):
    if not is_admin(_me(request), db):
        return RedirectResponse("/family", status_code=303)
    row = db.get(User, user_id)
    if row is None:
        return RedirectResponse("/family?error=Человек не найден", status_code=303)
    return _edit(request, db, "edit_user.html", row)


@router.post("/web/users/{user_id}")
def save_user(
    user_id: int,
    request: Request,
    display_name: str = Form(),
    login: str = Form(),
    role: str = Form(),
    password: str = Form(""),
    wifi_mac: str = Form(""),
    db: Session = Depends(get_db),
):
    if not is_admin(_me(request), db):
        return RedirectResponse("/family", status_code=303)
    row = db.get(User, user_id)
    if row is None:
        return RedirectResponse("/family?error=Человек не найден", status_code=303)
    if db.get(Role, role) is None:
        return _edit(request, db, "edit_user.html", row, "Неизвестная роль")
    login = login.strip()
    display_name = display_name.strip()
    if len(login) < 2 or not display_name:
        return _edit(request, db, "edit_user.html", row, "Нужны login и display_name")
    if password and len(password) < 4:
        return _edit(request, db, "edit_user.html", row, "Пароль — минимум 4 символа или пусто")
    row.login = login
    row.display_name = display_name
    row.role = role
    row.wifi_mac = normalize_mac(wifi_mac) or None
    if password:
        row.password_hash = hash_password(password)
    try:
        db.commit()
    except IntegrityError:
        db.rollback()
        return _edit(request, db, "edit_user.html", row, "Такой login уже есть")
    return RedirectResponse("/family?ok=Сохранено", status_code=303)


@router.post("/web/users/{user_id}/delete")
def delete_user(user_id: int, request: Request, db: Session = Depends(get_db)):
    if not is_admin(_me(request), db):
        return RedirectResponse("/family", status_code=303)
    row = db.get(User, user_id)
    if row is None:
        return RedirectResponse("/family?error=Человек не найден", status_code=303)
    if row.id == _me(request).id:
        return RedirectResponse("/family?error=Нельзя удалить себя", status_code=303)
    if db.query(User).count() <= 1:
        return RedirectResponse("/family?error=Нельзя удалить последнего", status_code=303)
    db.query(AuthSession).filter(AuthSession.user_id == user_id).delete(synchronize_session=False)
    db.query(Task).filter(Task.assignee_id == user_id).update(
        {Task.assignee_id: None},
        synchronize_session=False,
    )
    db.delete(row)
    db.commit()
    return RedirectResponse("/family?ok=Человек удалён", status_code=303)


@router.get("/edit/tasks/{task_id}", response_class=HTMLResponse)
def edit_task_page(task_id: int, request: Request, db: Session = Depends(get_db)):
    row = db.get(Task, task_id)
    actor = getattr(request.state, "user", None)
    if row is None or not task_readable(db, row, actor):
        return RedirectResponse("/?error=Эту задачу нельзя открыть", status_code=303)
    return _edit(request, db, "edit_task.html", row)


@router.post("/web/tasks/{task_id}")
def save_task(
    task_id: int,
    request: Request,
    title: str = Form(),
    assignee_id: str = Form(""),
    description: str = Form(""),
    status: str = Form(),
    due_at: str = Form(""),
    importance: str = Form(TaskImportance.normal.value),
    needs_control: str = Form(""),
    db: Session = Depends(get_db),
):
    row = db.get(Task, task_id)
    actor = getattr(request.state, "user", None)
    if row is None or not task_readable(db, row, actor):
        return RedirectResponse("/?error=Эту задачу нельзя изменить", status_code=303)
    title = title.strip()
    if not title:
        return _edit(request, db, "edit_task.html", row, "У task нужен title")
    if importance not in IMPORTANCE_LABELS:
        return _edit(request, db, "edit_task.html", row, "Неизвестная важность")
    assigned = int(assignee_id) if assignee_id else None
    if assigned is not None:
        person = db.get(User, assigned)
        if person is None:
            return _edit(request, db, "edit_task.html", row, "assignee_id не найден")
    if status not in {s.value for s in TaskStatus}:
        return _edit(request, db, "edit_task.html", row, "Неизвестный status")
    parsed_due = None
    if due_at.strip():
        try:
            parsed_due = datetime.fromisoformat(due_at)
        except ValueError:
            return _edit(request, db, "edit_task.html", row, "due_at в неправильном формате")
    row.title = title
    row.description = description.strip() or None
    row.assignee_id = assigned
    row.due_at = parsed_due
    row.importance = importance
    row.needs_control = needs_control == "1"
    if status != row.status:
        error = change_task_status(db, row, actor, status)
        if error:
            db.rollback()
            return _edit(request, db, "edit_task.html", row, error)
    row.updated_at = datetime.now(timezone.utc)
    db.commit()
    return RedirectResponse("/?ok=task сохранён", status_code=303)


@router.post("/web/tasks/{task_id}/remove")
def remove_archived_task(task_id: int, request: Request, db: Session = Depends(get_db)):
    task = db.get(Task, task_id)
    if task is None:
        return RedirectResponse(_dela_back(request, error="task не найден"), status_code=303)
    actor = getattr(request.state, "user", None)
    error = purge_archived_task(db, task, actor)
    if error:
        return RedirectResponse(_dela_back(request, error=error), status_code=303)
    return RedirectResponse(_dela_back(request, ok="Задача удалена"), status_code=303)


@router.post("/web/tasks/{task_id}/delete")
def delete_task(task_id: int, request: Request, db: Session = Depends(get_db)):
    row = db.get(Task, task_id)
    if row is None:
        return RedirectResponse("/?error=task не найден", status_code=303)
    actor = getattr(request.state, "user", None)
    error = change_task_status(db, row, actor, TaskStatus.done.value)
    if error:
        return RedirectResponse(f"/?error={quote(error)}", status_code=303)
    db.commit()
    return RedirectResponse("/?ok=Задача в архиве", status_code=303)


_TASK_SCOPES = {"active", "archive", "all"}
_TASK_WHOS = {"all", "mine", "author"}


def _task_view(scope: str | None, who: str | None, high: str | None) -> tuple[str, str, bool]:
    return (
        scope if scope in _TASK_SCOPES else "active",
        who if who in _TASK_WHOS else "all",
        high == "1",
    )


def _tasks_query(scope: str, who: str, high: bool) -> str:
    parts: list[str] = []
    if scope != "active":
        parts.append(f"scope={scope}")
    if who != "all":
        parts.append(f"who={who}")
    if high:
        parts.append("high=1")
    return "&".join(parts)


def _filter_href(base: tuple[str, str, bool], **over) -> str:
    scope, who, high = base
    if "scope" in over:
        scope = over["scope"]
    if "who" in over:
        who = over["who"]
    if "high" in over:
        high = bool(over["high"])
    query = _tasks_query(scope, who, high)
    if not query:
        return "/dela"
    return "/dela?" + query


def _dela_back(request: Request, ok: str | None = None, error: str | None = None) -> str:
    scope, who, high = _task_view(
        request.query_params.get("scope"),
        request.query_params.get("who"),
        request.query_params.get("high"),
    )
    parts: list[str] = []
    filters = _tasks_query(scope, who, high)
    if filters:
        parts.append(filters)
    if ok:
        parts.append(f"ok={quote(ok)}")
    if error:
        parts.append(f"error={quote(error)}")
    if not parts:
        return "/dela"
    return "/dela?" + "&".join(parts)


@router.get("/dela", response_class=HTMLResponse)
def tasks_page(
    request: Request,
    error: str | None = None,
    ok: str | None = None,
    scope: str = "active",
    who: str = "all",
    high: str = "",
    db: Session = Depends(get_db),
):
    ctx = _ctx(request, db, "tasks", error, ok)
    scope, who, high_on = _task_view(scope, who, high)
    user = ctx["current_user"]
    user_id = user.id if user is not None else None
    picked = []
    for task in ctx["tasks"]:
        if high_on and task.importance != "high":
            continue
        if who == "mine" and task.assignee_id != user_id:
            continue
        if who == "author" and task.created_by_id != user_id:
            continue
        if scope == "active" and task.archived:
            continue
        if scope == "archive" and not task.archived:
            continue
        picked.append(task)
    ctx["tasks"] = picked
    ctx["scope"] = scope
    ctx["who"] = who
    ctx["high"] = high_on
    ctx["filter_qs"] = _tasks_query(scope, who, high_on)
    ctx["filter_href"] = lambda **kw: _filter_href((scope, who, high_on), **kw)
    return templates.TemplateResponse("tasks.html", ctx)


@router.get("/calendar", response_class=HTMLResponse)
def calendar_page(
    request: Request,
    error: str | None = None,
    ok: str | None = None,
    ym: str | None = None,
    day: str | None = None,
    db: Session = Depends(get_db),
):
    ctx = _ctx(request, db, "calendar", error, ok)
    _fill_calendar(ctx, ym, day)
    return templates.TemplateResponse("calendar.html", ctx)


@router.get("/tv", response_class=HTMLResponse)
def tv_board(request: Request, db: Session = Depends(get_db)):
    ctx = _ctx(request, db, "tv")
    presence = load_presence(db)
    ctx["presence"] = presence
    ctx["board"] = _board_payload(ctx, presence)
    return templates.TemplateResponse("tv.html", ctx)


@router.get("/home", response_class=HTMLResponse)
def home_page(
    request: Request,
    error: str | None = None,
    ok: str | None = None,
    db: Session = Depends(get_db),
):
    ctx = _ctx(request, db, "home", error, ok)
    ctx["presence"] = load_presence(db)
    return templates.TemplateResponse("home.html", ctx)


@router.post("/web/settings/router")
def save_router(
    request: Request,
    router_type: str = Form("auto"),
    router_url: str = Form(""),
    router_login: str = Form(""),
    router_password: str = Form(""),
    db: Session = Depends(get_db),
):
    denied = _require_admin_settings(request, db)
    if denied is not None:
        return denied
    kind = router_type.strip().lower()
    if kind not in {"auto", "tenda", "keenetic"}:
        kind = "auto"
    set_setting(db, "router_type", kind)
    set_setting(db, "router_url", router_url.strip())
    set_setting(db, "router_login", router_login.strip())
    if router_password.strip():
        set_setting(db, "router_password", router_password.strip())
    return RedirectResponse("/settings?ok=Роутер сохранён", status_code=303)


@router.post("/web/settings/keenetic")
def save_keenetic_compat(
    request: Request,
    keenetic_url: str = Form(""),
    keenetic_login: str = Form(""),
    keenetic_password: str = Form(""),
    db: Session = Depends(get_db),
):
    return save_router(
        request,
        router_type="auto",
        router_url=keenetic_url,
        router_login=keenetic_login,
        router_password=keenetic_password,
        db=db,
    )


@router.post("/web/settings/macs")
async def save_macs(request: Request, db: Session = Depends(get_db)):
    if not is_admin(_me(request), db):
        return _render(request, db, "family", "MAC может менять только администратор")
    form = await request.form()
    for person in db.query(User).all():
        raw = normalize_mac(str(form.get(f"mac_{person.id}", "")))
        person.wifi_mac = raw or None
    db.commit()
    return RedirectResponse("/family?ok=MAC-адреса сохранены", status_code=303)


@router.post("/web/events")
def add_event(
    request: Request,
    title: str = Form(),
    start_date: str = Form(),
    notes: str = Form(""),
    birthday: str = Form(""),
    person_id: str = Form(""),
    db: Session = Depends(get_db),
):
    try:
        start = date.fromisoformat(start_date)
    except ValueError:
        return _render(request, db, "calendar", "Нужна дата")
    household = seed_default_household(db)
    person = int(person_id) if person_id.strip().isdigit() else None
    if person is not None:
        row = db.get(User, person)
        if row is None or row.household_id != household.id:
            return _render(request, db, "calendar", "Такого человека нет")
    is_birthday = birthday == "1"
    event = CalendarEvent(
        household_id=household.id,
        title=title.strip(),
        kind=EventKind.birthday.value if is_birthday else EventKind.other.value,
        start_date=start,
        end_date=None,
        yearly=is_birthday,
        person_id=person,
        notes=notes.strip() or None,
    )
    db.add(event)
    db.commit()
    return RedirectResponse(
        f"/calendar?ym={start:%Y-%m}&day={start.isoformat()}&ok=Событие добавлено",
        status_code=303,
    )


@router.post("/web/events/{event_id}/delete")
def delete_event_web(
    event_id: int,
    ym: str = Form(""),
    day: str = Form(""),
    db: Session = Depends(get_db),
):
    event = db.get(CalendarEvent, event_id)
    if event is None:
        return RedirectResponse("/calendar?error=Событие не найдено", status_code=303)
    stamp = event.start_date
    db.delete(event)
    db.commit()
    month = ym.strip() or f"{stamp:%Y-%m}"
    picked = day.strip() or stamp.isoformat()
    return RedirectResponse(
        f"/calendar?ym={month}&day={picked}&ok=Событие удалено",
        status_code=303,
    )

