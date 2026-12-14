import re

from fastapi import APIRouter, Depends, HTTPException, Request
from pydantic import BaseModel, Field
from sqlalchemy.orm import Session

from app.auth import require_admin
from app.db import get_db
from app.models import Role, User

router = APIRouter(prefix="/roles", tags=["roles"])


class RoleOut(BaseModel):
    code: str
    title: str
    admin: bool
    see_family: bool
    system: bool

    model_config = {"from_attributes": True}


class RoleIn(BaseModel):
    code: str = Field(min_length=1, max_length=20)
    title: str = Field(min_length=1, max_length=80)
    see_family: bool = False


@router.get("", response_model=list[RoleOut])
def list_roles(db: Session = Depends(get_db)) -> list[Role]:
    return db.query(Role).order_by(Role.title).all()


@router.post("", response_model=RoleOut, status_code=201)
def create_role(body: RoleIn, request: Request, db: Session = Depends(get_db)) -> Role:
    require_admin(request, db)
    code = body.code.strip().lower()
    title = body.title.strip()
    if not re.fullmatch(r"[a-z][a-z0-9_]{0,19}", code):
        raise HTTPException(status_code=400, detail="Код роли: латиница, цифры, подчёркивание")
    if not title:
        raise HTTPException(status_code=400, detail="Нужно название роли")
    if db.get(Role, code) is not None:
        raise HTTPException(status_code=409, detail="Такая роль уже есть")
    row = Role(code=code, title=title, admin=False, see_family=body.see_family, system=False)
    db.add(row)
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
