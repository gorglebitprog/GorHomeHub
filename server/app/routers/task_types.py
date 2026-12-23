import re

from fastapi import APIRouter, Depends, HTTPException, Request
from pydantic import BaseModel, Field
from sqlalchemy.orm import Session

from app.auth import require_user
from app.db import get_db
from app.models import Task, TaskType

router = APIRouter(prefix="/task-types", tags=["task-types"])
COLOR_RE = re.compile(r"^#[0-9A-Fa-f]{6}$")


class TaskTypeOut(BaseModel):
    id: int
    title: str
    color: str
    sort_order: int

    model_config = {"from_attributes": True}


class TaskTypeCreate(BaseModel):
    title: str = Field(min_length=1, max_length=40)
    color: str = "#9A3B12"


class TaskTypeUpdate(BaseModel):
    title: str | None = Field(default=None, min_length=1, max_length=40)
    color: str | None = None


def clean_color(value: str | None) -> str | None:
    text = (value or "").strip()
    if not text:
        return None
    if not text.startswith("#"):
        text = "#" + text
    if not COLOR_RE.match(text):
        return None
    return text.upper()


def clean_title(value: str | None) -> str:
    return (value or "").strip()


def type_or_400(db: Session, type_id: int | None) -> None:
    if type_id is None:
        return
    if db.get(TaskType, type_id) is None:
        raise HTTPException(status_code=400, detail="Такого типа нет")


@router.get("", response_model=list[TaskTypeOut])
def list_task_types(request: Request, db: Session = Depends(get_db)) -> list[TaskType]:
    require_user(request, db)
    return db.query(TaskType).order_by(TaskType.sort_order, TaskType.id).all()


@router.post("", response_model=TaskTypeOut, status_code=201)
def create_task_type(body: TaskTypeCreate, request: Request, db: Session = Depends(get_db)) -> TaskType:
    require_user(request, db)
    title = clean_title(body.title)
    color = clean_color(body.color)
    if not title:
        raise HTTPException(status_code=400, detail="Нужно название типа")
    if color is None:
        raise HTTPException(status_code=400, detail="Цвет в формате #RRGGBB")
    if db.query(TaskType).filter(TaskType.title == title).first() is not None:
        raise HTTPException(status_code=400, detail="Такой тип уже есть")
    last = db.query(TaskType).order_by(TaskType.sort_order.desc(), TaskType.id.desc()).first()
    row = TaskType(title=title, color=color, sort_order=(last.sort_order + 1) if last else 1)
    db.add(row)
    db.commit()
    db.refresh(row)
    return row


@router.patch("/{type_id}", response_model=TaskTypeOut)
def update_task_type(
    type_id: int,
    body: TaskTypeUpdate,
    request: Request,
    db: Session = Depends(get_db),
) -> TaskType:
    require_user(request, db)
    row = db.get(TaskType, type_id)
    if row is None:
        raise HTTPException(status_code=404, detail="Тип не найден")
    data = body.model_dump(exclude_unset=True)
    if "title" in data:
        title = clean_title(data["title"])
        if not title:
            raise HTTPException(status_code=400, detail="Нужно название типа")
        clash = db.query(TaskType).filter(TaskType.title == title, TaskType.id != type_id).first()
        if clash is not None:
            raise HTTPException(status_code=400, detail="Такой тип уже есть")
        row.title = title
    if "color" in data:
        color = clean_color(data["color"])
        if color is None:
            raise HTTPException(status_code=400, detail="Цвет в формате #RRGGBB")
        row.color = color
    db.commit()
    db.refresh(row)
    return row


@router.delete("/{type_id}")
def delete_task_type(type_id: int, request: Request, db: Session = Depends(get_db)) -> dict[str, str]:
    require_user(request, db)
    row = db.get(TaskType, type_id)
    if row is None:
        raise HTTPException(status_code=404, detail="Тип не найден")
    db.query(Task).filter(Task.type_id == type_id).update({Task.type_id: None}, synchronize_session=False)
    db.delete(row)
    db.commit()
    return {"status": "ok"}
