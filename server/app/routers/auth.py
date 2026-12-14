from fastapi import APIRouter, Depends, HTTPException, Request, Response
from pydantic import BaseModel, Field
from sqlalchemy.orm import Session

from app.auth import COOKIE_NAME, drop_session, issue_session, token_from_request, user_from_request
from app.db import get_db
from app.models import User
from app.schemas import UserOut
from app.security import verify_password

router = APIRouter(prefix="/auth", tags=["auth"])


class LoginIn(BaseModel):
    login: str = Field(min_length=2, max_length=50)
    password: str = Field(min_length=4, max_length=100)


class LoginOut(BaseModel):
    token: str
    user: UserOut


def _check_login(db: Session, login: str, password: str) -> User:
    user = db.query(User).filter(User.login == login.strip()).first()
    if user is None or not verify_password(password, user.password_hash):
        raise HTTPException(status_code=401, detail="Неверный логин или пароль")
    return user


@router.post("/login", response_model=LoginOut)
def login_json(body: LoginIn, db: Session = Depends(get_db)) -> LoginOut:
    user = _check_login(db, body.login, body.password)
    token = issue_session(db, user)
    return LoginOut(token=token, user=UserOut.model_validate(user))


@router.get("/me", response_model=UserOut)
def me(request: Request, db: Session = Depends(get_db)) -> User:
    user = user_from_request(request, db)
    if user is None:
        raise HTTPException(status_code=401, detail="Not authenticated")
    return user


@router.post("/logout")
def logout_json(request: Request, response: Response, db: Session = Depends(get_db)) -> dict[str, str]:
    drop_session(db, token_from_request(request))
    response.delete_cookie(COOKIE_NAME, path="/")
    return {"status": "ok"}
