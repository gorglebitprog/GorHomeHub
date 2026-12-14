from datetime import datetime, timezone

from fastapi import APIRouter, Depends, HTTPException, Query
from sqlalchemy.orm import Session

from app.db import get_db
from app.models import Household, Task, User
from app.schemas import TaskCreate, TaskOut, TaskUpdate
from app.seed import seed_default_household

router = APIRouter(prefix="/tasks", tags=["tasks"])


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
    assignee_id: int | None = Query(default=None),
    status: str | None = Query(default=None),
    db: Session = Depends(get_db),
) -> list[Task]:
    query = db.query(Task)
    if assignee_id is not None:
        query = query.filter(Task.assignee_id == assignee_id)
    if status is not None:
        query = query.filter(Task.status == status)
    return query.order_by(Task.id.desc()).all()


@router.get("/{task_id}", response_model=TaskOut)
def get_task(task_id: int, db: Session = Depends(get_db)) -> Task:
    task = db.get(Task, task_id)
    if task is None:
        raise HTTPException(status_code=404, detail="Task not found")
    return task


@router.post("", response_model=TaskOut, status_code=201)
def create_task(body: TaskCreate, db: Session = Depends(get_db)) -> Task:
    household = _household_or_404(db, body.household_id)
    _assignee_or_400(db, body.assignee_id, household.id)
    task = Task(
        household_id=household.id,
        title=body.title.strip(),
        description=body.description,
        assignee_id=body.assignee_id,
        due_at=body.due_at,
    )
    db.add(task)
    db.commit()
    db.refresh(task)
    return task


@router.patch("/{task_id}", response_model=TaskOut)
def update_task(task_id: int, body: TaskUpdate, db: Session = Depends(get_db)) -> Task:
    task = db.get(Task, task_id)
    if task is None:
        raise HTTPException(status_code=404, detail="Task not found")

    data = body.model_dump(exclude_unset=True)
    if "assignee_id" in data:
        _assignee_or_400(db, data["assignee_id"], task.household_id)
    if "status" in data and data["status"] is not None:
        data["status"] = data["status"].value
    if "title" in data and data["title"] is not None:
        data["title"] = data["title"].strip()

    for key, value in data.items():
        setattr(task, key, value)
    task.updated_at = datetime.now(timezone.utc)
    db.commit()
    db.refresh(task)
    return task
