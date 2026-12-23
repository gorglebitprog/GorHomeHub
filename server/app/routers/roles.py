import re

from fastapi import APIRouter, Depends, HTTPException, Request
from pydantic import BaseModel, Field
from sqlalchemy.orm import Session

from app.auth import require_admin
from app.db import get_db
from app.models import Role, User

router = APIRouter(prefix="/roles", tags=["roles"])
CODE_RE = re.compile(r"^[a-z][a-z0-9_]{1,19}$")


class RoleOut(BaseModel):
    code: str
    title: str
    admin: bool
    see_family: bool
    system: bool

    model_config = {"from_attributes": True}


class RoleCreate(BaseModel):
    code: str = Field(min_length=2, max_length=20)
    title: str = Field(min_length=1, max_length=80)
    admin: bool = False
    see_family: bool = False


class RoleUpdate(BaseModel):
    title: str | None = Field(default=None, min_length=1, max_length=80)
    admin: bool | None = None
    see_family: bool | None = None


def clean_code(value: str) -> str | None:
    text = (value or "").strip().lower()
    if not CODE_RE.match(text):
        return None
    return text


def clean_role_title(value: str | None) -> str:
    return (value or "").strip()


@router.get("", response_model=list[RoleOut])
def list_roles(db: Session = Depends(get_db)) -> list[Role]:
    return db.query(Role).order_by(Role.title).all()


@router.post("", response_model=RoleOut, status_code=201)
def create_role(body: RoleCreate, request: Request, db: Session = Depends(get_db)) -> Role:
    require_admin(request, db)
    code = clean_code(body.code)
    title = clean_role_title(body.title)
    if code is None:
        raise HTTPException(status_code=400, detail="Код роли: латиница, от 2 знаков")
    if not title:
        raise HTTPException(status_code=400, detail="Нужно название роли")
    if db.get(Role, code) is not None:
        raise HTTPException(status_code=400, detail="Такая роль уже есть")
    row = Role(code=code, title=title, admin=body.admin, see_family=body.see_family, system=False)
    db.add(row)
    db.commit()
    db.refresh(row)
    return row


@router.patch("/{code}", response_model=RoleOut)
def update_role(code: str, body: RoleUpdate, request: Request, db: Session = Depends(get_db)) -> Role:
    require_admin(request, db)
    row = db.get(Role, code)
    if row is None:
        raise HTTPException(status_code=404, detail="Роль не найдена")
    data = body.model_dump(exclude_unset=True)
    if "title" in data:
        title = clean_role_title(data["title"])
        if not title:
            raise HTTPException(status_code=400, detail="Нужно название роли")
        row.title = title
    if not row.system:
        if "admin" in data and data["admin"] is not None:
            row.admin = bool(data["admin"])
        if "see_family" in data and data["see_family"] is not None:
            row.see_family = bool(data["see_family"])
    db.commit()
    db.refresh(row)
    return row


@router.delete("/{code}")
def delete_role(code: str, request: Request, db: Session = Depends(get_db)) -> dict[str, str]:
    require_admin(request, db)
    row = db.get(Role, code)
    if row is None:
        raise HTTPException(status_code=404, detail="Роль не найдена")
    if row.system:
        raise HTTPException(status_code=400, detail="Системную роль нельзя удалить")
    if db.query(User).filter(User.role == code).count():
        raise HTTPException(status_code=400, detail="Роль назначена людям")
    db.delete(row)
    db.commit()
    return {"status": "ok"}
