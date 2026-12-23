from datetime import date, datetime, time, timedelta, timezone

from fastapi import APIRouter, Depends, HTTPException, Query, Request
from pydantic import BaseModel
from sqlalchemy import func, or_
from sqlalchemy.orm import Session, joinedload

from app.auth import is_admin
from app.db import get_db
from app.models import (
    Household,
    Task,
    TaskImportance,
    TaskNotice,
    TaskReminder,
    TaskStatus,
    TaskType,
    User,
    importance_rank,
    task_visible,
)
from app.routers.task_types import type_or_400
from app.schemas import TaskCreate, TaskOut, TaskUpdate
from app.seed import seed_default_household

router = APIRouter(prefix="/tasks", tags=["tasks"])
FEED_PAGE = 50


def roll_overdue_tasks(db: Session) -> None:
    """Open tasks whose day already passed move onto today. The task stays one task."""
    today = date.today()
    midnight = datetime.combine(today, time.min)
    rows = (
        db.query(Task)
        .filter(Task.archived.is_(False))
        .filter(Task.status == TaskStatus.open.value)
        .filter(Task.due_at.is_not(None))
        .filter(Task.due_at < midnight)
        .all()
    )
    if not rows:
        return
    for task in rows:
        due = task.due_at
        if due is None:
            continue
        if task.repeat_rule == "weekly" and not (task.repeat_days or "").strip():
            task.repeat_days = str(due.date().isoweekday())
        task.due_at = datetime.combine(today, due.time())
    db.commit()


def task_readable(db: Session, task: Task, actor: User | None) -> bool:
    if actor is not None and is_admin(actor, db):
        return True
    actor_id = actor.id if actor is not None else None
    return task_visible(task.assignee_id, task.created_by_id, actor_id)


def task_edit_error(db: Session, task: Task, actor: User | None) -> str | None:
    if not task_readable(db, task, actor):
        return "Эту задачу нельзя изменить"
    if task.archived:
        return "Задачу из архива нельзя изменить"
    return None


def apply_task_content(
    task: Task,
    *,
    title: str,
    description: str | None,
    assignee_id: int | None,
    due_at: datetime | None,
    importance: str,
    needs_control: bool,
    repeat_rule: str,
    repeat_days: str,
    type_id: int | None = None,
) -> str | None:
    title = title.strip()
    if not title:
        return "Нужно название задачи"
    if importance not in {item.value for item in TaskImportance}:
        return "Неизвестная важность"
    rule, days = clean_repeat(repeat_rule, repeat_days)
    if (repeat_rule or "").strip().lower() == "weekly" and not days:
        return "Выберите дни повтора"
    task.title = title
    task.description = (description or "").strip() or None
    task.assignee_id = assignee_id
    task.due_at = due_at
    task.importance = importance
    task.needs_control = needs_control
    task.repeat_rule = rule
    task.repeat_days = days
    task.type_id = type_id
    task.updated_at = datetime.now(timezone.utc)
    return None


def change_task_status(db: Session, task: Task, actor: User | None, status: str) -> str | None:
    if not task_readable(db, task, actor):
        return "Эту задачу нельзя изменить"
    actor_id = actor.id if actor is not None else None
    error = task.status_change_error(actor_id, status)
    if error:
        return error
    task.apply_status(status)
    note_for_author(
        db,
        task,
        actor_id,
        actor.display_name if actor is not None else "",
        status,
    )
    if task.archived:
        spawn_next_repeat(db, task)
    task.updated_at = datetime.now(timezone.utc)
    return None


def clean_repeat(rule: str, days: str) -> tuple[str, str]:
    kind = (rule or "").strip().lower()
    if kind == "daily":
        return "daily", ""
    if kind != "weekly":
        return "", ""
    picked: list[int] = []
    for piece in (days or "").replace(" ", "").split(","):
        if not piece.isdigit():
            continue
        number = int(piece)
        if 1 <= number <= 7 and number not in picked:
            picked.append(number)
    if not picked:
        return "", ""
    picked.sort()
    return "weekly", ",".join(str(number) for number in picked)


def _next_repeat_day(task: Task, today: date) -> date:
    if task.repeat_rule == "daily":
        return today + timedelta(days=1)
    wanted = {int(piece) for piece in (task.repeat_days or "").split(",") if piece.isdigit()}
    if not wanted and task.due_at is not None:
        wanted.add(task.due_at.date().isoweekday())
    if not wanted:
        return today + timedelta(days=1)
    day = today + timedelta(days=1)
    for _ in range(7):
        if day.isoweekday() in wanted:
            return day
        day += timedelta(days=1)
    return today + timedelta(days=7)


def spawn_next_repeat(db: Session, task: Task) -> None:
    if task.repeat_rule not in {"daily", "weekly"}:
        return
    today = date.today()
    nxt = _next_repeat_day(task, today)
    clock = task.due_at.time() if task.due_at is not None else time(0, 0)
    db.add(
        Task(
            household_id=task.household_id,
            title=task.title,
            description=task.description,
            assignee_id=task.assignee_id,
            created_by_id=task.created_by_id,
            importance=task.importance,
            needs_control=task.needs_control,
            due_at=datetime.combine(nxt, clock),
            repeat_rule=task.repeat_rule,
            repeat_days=task.repeat_days or "",
            type_id=task.type_id,
        )
    )


def _page_last_id(rows: list, table_max: int) -> int:
    if len(rows) >= FEED_PAGE:
        return int(rows[-1].id)
    return int(table_max or 0)


class ReminderOut(BaseModel):
    id: int
    task_id: int
    assignee_id: int
    title: str
    from_name: str


class RemindersOut(BaseModel):
    items: list[ReminderOut]
    last_id: int


class NoticeOut(BaseModel):
    id: int
    task_id: int
    title: str
    from_name: str
    kind: str


class NoticesOut(BaseModel):
    items: list[NoticeOut]
    last_id: int


def note_for_author(db: Session, task: Task, actor_id: int | None, from_name: str, status: str) -> None:
    if status not in {TaskStatus.done.value, TaskStatus.review.value}:
        return
    author_id = task.created_by_id
    if author_id is None or actor_id is None or actor_id == author_id:
        return
    db.add(
        TaskNotice(
            user_id=author_id,
            task_id=task.id,
            title=task.title,
            from_name=from_name,
            kind=status,
        )
    )


def record_reminder(db: Session, task: Task, actor_id: int | None, from_name: str) -> TaskReminder | str:
    error = task.remind_error(actor_id)
    if error:
        return error
    row = TaskReminder(
        task_id=task.id,
        assignee_id=task.assignee_id,
        title=task.title,
        from_name=from_name,
    )
    db.add(row)
    db.commit()
    db.refresh(row)
    return row


def _household_or_404(db: Session, household_id: int | None) -> Household:
    if household_id is None:
        return seed_default_household(db)
    household = db.get(Household, household_id)
    if household is None:
        raise HTTPException(status_code=404, detail="Household not found")
    return household


def _assignee_or_400(db: Session, assignee_id: int | None, household_id: int) -> None:
    if assignee_id is None:
        return
    user = db.get(User, assignee_id)
    if user is None:
        raise HTTPException(status_code=400, detail="Assignee not found")
    if user.household_id != household_id:
        raise HTTPException(status_code=400, detail="Assignee is from another household")


@router.get("", response_model=list[TaskOut])
def list_tasks(
    request: Request,
    assignee_id: int | None = Query(default=None),
    status: str | None = Query(default=None),
    db: Session = Depends(get_db),
) -> list[Task]:
    roll_overdue_tasks(db)
    query = db.query(Task).options(joinedload(Task.creator), joinedload(Task.task_type))
    actor = getattr(request.state, "user", None)
    if actor is None:
        query = query.filter(Task.assignee_id.is_(None))
    elif not is_admin(actor, db):
        query = query.filter(
            or_(
                Task.assignee_id.is_(None),
                Task.assignee_id == actor.id,
                Task.created_by_id == actor.id,
            )
        )
    if assignee_id is not None:
        query = query.filter(Task.assignee_id == assignee_id)
    if status is not None:
        query = query.filter(Task.status == status)
    rows = query.all()
    rows.sort(key=lambda task: (importance_rank(task.importance), -task.id))
    return rows


@router.get("/reminders", response_model=RemindersOut)
def list_reminders(request: Request, after_id: int = 0, db: Session = Depends(get_db)) -> RemindersOut:
    actor = getattr(request.state, "user", None)
    actor_id = actor.id if actor is not None else 0
    rows = (
        db.query(TaskReminder)
        .filter(TaskReminder.id > after_id, TaskReminder.assignee_id == actor_id)
        .order_by(TaskReminder.id)
        .limit(FEED_PAGE)
        .all()
    )
    last = _page_last_id(rows, db.query(func.max(TaskReminder.id)).scalar() or 0)
    return RemindersOut(
        items=[
            ReminderOut(
                id=row.id,
                task_id=row.task_id,
                assignee_id=row.assignee_id,
                title=row.title,
                from_name=row.from_name,
            )
            for row in rows
        ],
        last_id=int(last),
    )


@router.get("/notices", response_model=NoticesOut)
def list_notices(request: Request, after_id: int = 0, db: Session = Depends(get_db)) -> NoticesOut:
    actor = getattr(request.state, "user", None)
    actor_id = actor.id if actor is not None else 0
    rows = (
        db.query(TaskNotice)
        .filter(TaskNotice.id > after_id, TaskNotice.user_id == actor_id)
        .order_by(TaskNotice.id)
        .limit(FEED_PAGE)
        .all()
    )
    last = _page_last_id(rows, db.query(func.max(TaskNotice.id)).scalar() or 0)
    return NoticesOut(
        items=[
            NoticeOut(
                id=row.id,
                task_id=row.task_id,
                title=row.title,
                from_name=row.from_name,
                kind=row.kind,
            )
            for row in rows
        ],
        last_id=int(last),
    )


@router.post("/{task_id}/remind")
def remind_task(task_id: int, request: Request, db: Session = Depends(get_db)) -> dict:
    task = db.get(Task, task_id)
    if task is None:
        raise HTTPException(status_code=404, detail="Task not found")
    actor = getattr(request.state, "user", None)
    if not task_readable(db, task, actor):
        raise HTTPException(status_code=404, detail="Task not found")
    result = record_reminder(
        db,
        task,
        actor.id if actor is not None else None,
        actor.display_name if actor is not None else "",
    )
    if isinstance(result, str):
        raise HTTPException(status_code=403, detail=result)
    return {"status": "ok"}


@router.get("/{task_id}", response_model=TaskOut)
def get_task(task_id: int, request: Request, db: Session = Depends(get_db)) -> Task:
    task = db.get(Task, task_id)
    actor = getattr(request.state, "user", None)
    if task is None or not task_readable(db, task, actor):
        raise HTTPException(status_code=404, detail="Task not found")
    return task


@router.post("", response_model=TaskOut, status_code=201)
def create_task(body: TaskCreate, request: Request, db: Session = Depends(get_db)) -> Task:
    household = _household_or_404(db, body.household_id)
    _assignee_or_400(db, body.assignee_id, household.id)
    type_or_400(db, body.type_id)
    actor = getattr(request.state, "user", None)
    rule, days = clean_repeat(body.repeat_rule, body.repeat_days)
    task = Task(
        household_id=household.id,
        title=body.title.strip(),
        description=body.description,
        assignee_id=body.assignee_id,
        created_by_id=actor.id if actor is not None else None,
        due_at=body.due_at or datetime.combine(date.today(), time(0, 0)),
        importance=body.importance.value,
        needs_control=body.needs_control,
        repeat_rule=rule,
        repeat_days=days,
        type_id=body.type_id,
    )
    db.add(task)
    db.commit()
    db.refresh(task)
    return task


@router.patch("/{task_id}", response_model=TaskOut)
def update_task(task_id: int, body: TaskUpdate, request: Request, db: Session = Depends(get_db)) -> Task:
    task = db.get(Task, task_id)
    actor = getattr(request.state, "user", None)
    if task is None or not task_readable(db, task, actor):
        raise HTTPException(status_code=404, detail="Task not found")

    data = body.model_dump(exclude_unset=True)
    content_keys = {key for key in data if key != "status"}
    if content_keys:
        error = task_edit_error(db, task, actor)
        if error:
            raise HTTPException(status_code=403, detail=error)
    if "assignee_id" in data:
        _assignee_or_400(db, data["assignee_id"], task.household_id)
    if "type_id" in data:
        type_or_400(db, data["type_id"])
    if "status" in data and data["status"] is not None:
        data["status"] = data["status"].value
    if "importance" in data and data["importance"] is not None:
        data["importance"] = data["importance"].value
    if "title" in data and data["title"] is not None:
        data["title"] = data["title"].strip()
        if not data["title"]:
            raise HTTPException(status_code=400, detail="Нужно название задачи")
    if "description" in data:
        text = data["description"]
        data["description"] = (text.strip() or None) if isinstance(text, str) else None
    if "repeat_rule" in data or "repeat_days" in data:
        wanted_rule = data["repeat_rule"] if "repeat_rule" in data else task.repeat_rule
        wanted_days = data["repeat_days"] if "repeat_days" in data else task.repeat_days
        if (wanted_rule or "").strip().lower() == "weekly":
            rule, days = clean_repeat(wanted_rule or "", wanted_days or "")
            if not days:
                raise HTTPException(status_code=400, detail="Выберите дни повтора")
        else:
            rule, days = clean_repeat(wanted_rule or "", wanted_days or "")
        data["repeat_rule"] = rule
        data["repeat_days"] = days

    status = data.pop("status", None)
    for key, value in data.items():
        setattr(task, key, value)
    if status is not None:
        error = change_task_status(db, task, actor, status)
        if error:
            db.rollback()
            raise HTTPException(status_code=403, detail=error)
    task.updated_at = datetime.now(timezone.utc)
    db.commit()
    db.refresh(task)
    return task


def purge_archived_task(db: Session, task: Task, actor: User | None) -> str | None:
    if actor is None or not is_admin(actor, db):
        return "Удалить из архива может только администратор"
    if not task.archived:
        return "Удалить можно только задачу из архива"
    db.query(TaskNotice).filter(TaskNotice.task_id == task.id).delete(synchronize_session=False)
    db.query(TaskReminder).filter(TaskReminder.task_id == task.id).delete(synchronize_session=False)
    db.delete(task)
    db.commit()
    return None


@router.delete("/{task_id}")
def delete_task(task_id: int, request: Request, db: Session = Depends(get_db)) -> dict[str, str]:
    task = db.get(Task, task_id)
    if task is None:
        raise HTTPException(status_code=404, detail="Task not found")
    actor = getattr(request.state, "user", None)
    error = purge_archived_task(db, task, actor)
    if error == "Удалить можно только задачу из архива":
        raise HTTPException(status_code=400, detail=error)
    if error:
        raise HTTPException(status_code=403, detail=error)
    return {"status": "ok"}
