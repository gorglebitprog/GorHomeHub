from fastapi import APIRouter, Depends, HTTPException
from sqlalchemy.exc import IntegrityError
from sqlalchemy.orm import Session

from app.db import get_db
from app.hotspot import normalize_mac
from app.models import Household, Role, User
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


@router.post("", response_model=UserOut, status_code=201)
def create_user(body: UserCreate, db: Session = Depends(get_db)) -> User:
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
