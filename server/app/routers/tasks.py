from datetime import datetime, timezone

from fastapi import APIRouter, Depends, HTTPException, Query, Request
from pydantic import BaseModel
from sqlalchemy import func, or_
from sqlalchemy.orm import Session, joinedload

from app.db import get_db
from app.models import Household, Task, TaskNotice, TaskReminder, TaskStatus, User, importance_rank
from app.schemas import TaskCreate, TaskOut, TaskUpdate
from app.seed import seed_default_household

router = APIRouter(prefix="/tasks", tags=["tasks"])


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
    query = db.query(Task).options(joinedload(Task.creator))
    actor = getattr(request.state, "user", None)
    if actor is None:
        query = query.filter(Task.assignee_id.is_(None))
    else:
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
        .limit(50)
        .all()
    )
    last = db.query(func.max(TaskReminder.id)).scalar() or 0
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
        .limit(50)
        .all()
    )
    last = db.query(func.max(TaskNotice.id)).scalar() or 0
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
def get_task(task_id: int, db: Session = Depends(get_db)) -> Task:
    task = db.get(Task, task_id)
    if task is None:
        raise HTTPException(status_code=404, detail="Task not found")
    return task


@router.post("", response_model=TaskOut, status_code=201)
def create_task(body: TaskCreate, request: Request, db: Session = Depends(get_db)) -> Task:
    household = _household_or_404(db, body.household_id)
    _assignee_or_400(db, body.assignee_id, household.id)
    actor = getattr(request.state, "user", None)
    task = Task(
        household_id=household.id,
        title=body.title.strip(),
        description=body.description,
        assignee_id=body.assignee_id,
        created_by_id=actor.id if actor is not None else None,
        due_at=body.due_at,
        importance=body.importance.value,
        needs_control=body.needs_control,
    )
    db.add(task)
    db.commit()
    db.refresh(task)
    return task


@router.patch("/{task_id}", response_model=TaskOut)
def update_task(task_id: int, body: TaskUpdate, request: Request, db: Session = Depends(get_db)) -> Task:
    task = db.get(Task, task_id)
    if task is None:
        raise HTTPException(status_code=404, detail="Task not found")

    data = body.model_dump(exclude_unset=True)
    if "assignee_id" in data:
        _assignee_or_400(db, data["assignee_id"], task.household_id)
    if "status" in data and data["status"] is not None:
        data["status"] = data["status"].value
    if "importance" in data and data["importance"] is not None:
        data["importance"] = data["importance"].value
    if "title" in data and data["title"] is not None:
        data["title"] = data["title"].strip()

    status = data.pop("status", None)
    for key, value in data.items():
        setattr(task, key, value)
    if status is not None:
        actor = getattr(request.state, "user", None)
        error = task.status_change_error(actor.id if actor is not None else None, status)
        if error:
            db.rollback()
            raise HTTPException(status_code=403, detail=error)
        task.apply_status(status)
        note_for_author(
            db,
            task,
            actor.id if actor is not None else None,
            actor.display_name if actor is not None else "",
            status,
        )
    task.updated_at = datetime.now(timezone.utc)
    db.commit()
    db.refresh(task)
    return task
