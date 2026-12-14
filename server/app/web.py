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
from app.routers.tasks import note_for_author, record_reminder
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
    tasks = [task for task in tasks if task_visible(task.assignee_id, task.created_by_id, viewer_id)]
    events = db.query(CalendarEvent).order_by(CalendarEvent.start_date, CalendarEvent.id).all()
    event_rows = [to_out(item) for item in events]
    ts_ip = tailscale_ipv4()
    current_user = getattr(request.state, "user", None)
    role_rows = db.query(Role).order_by(Role.title).all()
    admin = is_admin(current_user, db)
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


def _shift_month(base: date, delta: int) -> date:
    month_index = base.month - 1 + delta
    year = base.year + month_index // 12
    month = month_index % 12 + 1
    return date(year, month, 1)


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
            days.append(
                {
                    "iso": cell.isoformat(),
                    "num": cell.day,
                    "in_month": cell.month == month,
                    "today": cell == today,
                    "picked": cell == picked,
                    "events": hits,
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
    db: Session = Depends(get_db),
):
    title = title.strip()
    if not title:
        return _render(request, db, "tasks", "Нужно название задачи")
    if importance not in IMPORTANCE_LABELS:
        return _render(request, db, "tasks", "Неизвестная важность")
    household = seed_default_household(db)
    assigned = int(assignee_id) if assignee_id else None
    if assigned is not None:
        person = db.get(User, assigned)
        if person is None:
            return _render(request, db, "tasks", "Такого человека нет")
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
                return _render(request, db, "tasks", "Неправильная дата")
    actor = getattr(request.state, "user", None)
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
    )
    db.add(task)
    db.commit()
    return RedirectResponse("/dela?ok=Задача добавлена", status_code=303)


@router.post("/web/tasks/{task_id}/status")
def set_task_status(
    task_id: int,
    request: Request,
    status: str = Form(),
    db: Session = Depends(get_db),
):
    task = db.get(Task, task_id)
    if task is None:
        return RedirectResponse("/dela?error=task не найден", status_code=303)
    if status not in {s.value for s in TaskStatus}:
        return RedirectResponse("/dela?error=Неизвестный status", status_code=303)
    actor = getattr(request.state, "user", None)
    error = task.status_change_error(actor.id if actor is not None else None, status)
    if error:
        return RedirectResponse(f"/dela?error={quote(error)}", status_code=303)
    task.apply_status(status)
    note_for_author(
        db,
        task,
        actor.id if actor is not None else None,
        actor.display_name if actor is not None else "",
        status,
    )
    db.commit()
    return RedirectResponse("/dela?ok=Статус обновлён", status_code=303)


@router.post("/web/tasks/{task_id}/remind")
def remind_task_web(task_id: int, request: Request, db: Session = Depends(get_db)):
    task = db.get(Task, task_id)
    if task is None:
        return RedirectResponse("/dela?error=task не найден", status_code=303)
    actor = getattr(request.state, "user", None)
    result = record_reminder(
        db,
        task,
        actor.id if actor is not None else None,
        actor.display_name if actor is not None else "",
    )
    if isinstance(result, str):
        return RedirectResponse(f"/dela?error={quote(result)}", status_code=303)
    return RedirectResponse("/dela?ok=Напоминание отправлено", status_code=303)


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
    if row is None:
        return RedirectResponse("/?error=task не найден", status_code=303)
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
    if row is None:
        return RedirectResponse("/?error=task не найден", status_code=303)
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
    row.apply_status(status)
    row.due_at = parsed_due
    row.importance = importance
    row.needs_control = needs_control == "1"
    db.commit()
    return RedirectResponse("/?ok=task сохранён", status_code=303)


@router.post("/web/tasks/{task_id}/delete")
def delete_task(task_id: int, db: Session = Depends(get_db)):
    row = db.get(Task, task_id)
    if row is None:
        return RedirectResponse("/?error=task не найден", status_code=303)
    row.apply_status(TaskStatus.done.value)
    db.commit()
    return RedirectResponse("/?ok=Задача в архиве", status_code=303)


@router.get("/dela", response_class=HTMLResponse)
def tasks_page(
    request: Request,
    error: str | None = None,
    ok: str | None = None,
    db: Session = Depends(get_db),
):
    return _render(request, db, "tasks", error, ok)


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
    db: Session = Depends(get_db),
):
    try:
        start = date.fromisoformat(start_date)
    except ValueError:
        return _render(request, db, "calendar", "Нужна дата")
    household = seed_default_household(db)
    event = CalendarEvent(
        household_id=household.id,
        title=title.strip(),
        kind=EventKind.other.value,
        start_date=start,
        end_date=None,
        yearly=False,
        person_id=None,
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

