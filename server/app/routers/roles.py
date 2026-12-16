from fastapi import APIRouter, Depends, HTTPException, Request
from pydantic import BaseModel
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


@router.get("", response_model=list[RoleOut])
def list_roles(db: Session = Depends(get_db)) -> list[Role]:
    return db.query(Role).order_by(Role.title).all()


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
