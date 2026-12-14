from fastapi import APIRouter, Depends, HTTPException, Request
from pydantic import BaseModel, Field
from sqlalchemy.exc import IntegrityError
from sqlalchemy.orm import Session

from app.auth import require_admin
from app.db import get_db
from app.hotspot import normalize_mac
from app.models import AuthSession, Household, Role, Task, User
from app.schemas import UserCreate, UserOut
from app.security import hash_password
from app.seed import seed_default_household

router = APIRouter(prefix="/users", tags=["users"])


@router.get("", response_model=list[UserOut])
def list_users(db: Session = Depends(get_db)) -> list[User]:
    return db.query(User).order_by(User.id).all()


@router.get("/{user_id}", response_model=UserOut)
def get_user(user_id: int, db: Session = Depends(get_db)) -> User:
    user = db.get(User, user_id)
    if user is None:
        raise HTTPException(status_code=404, detail="User not found")
    return user


class UserUpdate(BaseModel):
    display_name: str = Field(min_length=1, max_length=100)
    login: str = Field(min_length=2, max_length=50)
    role: str
    password: str = ""
    wifi_mac: str = ""


class MacItem(BaseModel):
    user_id: int
    wifi_mac: str = ""


@router.post("/macs")
def save_macs(body: list[MacItem], request: Request, db: Session = Depends(get_db)) -> dict[str, str]:
    require_admin(request, db)
    for item in body:
        person = db.get(User, item.user_id)
        if person is None:
            continue
        person.wifi_mac = normalize_mac(item.wifi_mac) or None
    db.commit()
    return {"status": "ok"}


@router.post("", response_model=UserOut, status_code=201)
def create_user(body: UserCreate, request: Request, db: Session = Depends(get_db)) -> User:
    require_admin(request, db)
    if body.household_id is None:
        household = seed_default_household(db)
    else:
        household = db.get(Household, body.household_id)
        if household is None:
            raise HTTPException(status_code=404, detail="Household not found")
    role_code = body.role.strip()
    if db.get(Role, role_code) is None:
        raise HTTPException(status_code=400, detail="Unknown role")

    user = User(
        household_id=household.id,
        login=body.login.strip(),
        display_name=body.display_name.strip(),
        role=role_code,
        password_hash=hash_password(body.password),
        wifi_mac=normalize_mac(body.wifi_mac) or None,
    )
    db.add(user)
    try:
        db.commit()
    except IntegrityError:
        db.rollback()
        raise HTTPException(status_code=409, detail="Login already exists")
    db.refresh(user)
    return user


@router.patch("/{user_id}", response_model=UserOut)
def update_user(user_id: int, body: UserUpdate, request: Request, db: Session = Depends(get_db)) -> User:
    actor = require_admin(request, db)
    row = db.get(User, user_id)
    if row is None:
        raise HTTPException(status_code=404, detail="Человек не найден")
    if db.get(Role, body.role) is None:
        raise HTTPException(status_code=400, detail="Неизвестная роль")
    login = body.login.strip()
    display_name = body.display_name.strip()
    if len(login) < 2 or not display_name:
        raise HTTPException(status_code=400, detail="Нужны имя и логин")
    if body.password and len(body.password) < 4:
        raise HTTPException(status_code=400, detail="Пароль — минимум 4 символа или пусто")
    row.login = login
    row.display_name = display_name
    row.role = body.role.strip()
    row.wifi_mac = normalize_mac(body.wifi_mac) or None
    if body.password:
        row.password_hash = hash_password(body.password)
    try:
        db.commit()
    except IntegrityError:
        db.rollback()
        raise HTTPException(status_code=409, detail="Такой логин уже есть")
    db.refresh(row)
    if actor.id == row.id:
        return row
    return row


@router.delete("/{user_id}")
def remove_user(user_id: int, request: Request, db: Session = Depends(get_db)) -> dict[str, str]:
    actor = require_admin(request, db)
    row = db.get(User, user_id)
    if row is None:
        raise HTTPException(status_code=404, detail="Человек не найден")
    if row.id == actor.id:
        raise HTTPException(status_code=400, detail="Нельзя удалить себя")
    if db.query(User).count() <= 1:
        raise HTTPException(status_code=400, detail="Нельзя удалить последнего")
    db.query(AuthSession).filter(AuthSession.user_id == user_id).delete(synchronize_session=False)
    db.query(Task).filter(Task.assignee_id == user_id).update(
        {Task.assignee_id: None},
        synchronize_session=False,
    )
    db.delete(row)
    db.commit()
    return {"status": "ok"}
