import secrets

from fastapi import HTTPException, Request
from sqlalchemy.orm import Session, joinedload

from app.models import AuthSession, Role, User, UserRole

COOKIE_NAME = "ghh_session"
COOKIE_MAX_AGE = 60 * 60 * 24 * 30


def issue_session(db: Session, user: User) -> str:
    token = secrets.token_hex(32)
    db.add(AuthSession(token=token, user_id=user.id))
    db.commit()
    return token


def drop_session(db: Session, token: str | None) -> None:
    if not token:
        return
    row = db.query(AuthSession).filter(AuthSession.token == token).first()
    if row is not None:
        db.delete(row)
        db.commit()


def token_from_request(request: Request) -> str | None:
    header = request.headers.get("authorization") or request.headers.get("Authorization")
    if header and header.lower().startswith("bearer "):
        return header.split(" ", 1)[1].strip() or None
    return request.cookies.get(COOKIE_NAME)


def user_from_request(request: Request, db: Session) -> User | None:
    token = token_from_request(request)
    if not token:
        return None
    row = (
        db.query(AuthSession)
        .options(joinedload(AuthSession.user))
        .filter(AuthSession.token == token)
        .first()
    )
    if row is None:
        return None
    return row.user


def is_public_path(path: str) -> bool:
    if path in {"/health", "/status"} or path.startswith("/static/"):
        return True
    if path in {"/login", "/logout", "/auth/login", "/auth/logout"}:
        return True
    return False


def is_admin(user: User | None, db: Session | None = None) -> bool:
    if user is None:
        return False
    if db is not None:
        row = db.get(Role, user.role)
        if row is not None:
            return bool(row.admin)
    return user.role == UserRole.admin.value


def can_see_family(user: User | None, db: Session | None = None) -> bool:
    if user is None:
        return False
    if db is not None:
        row = db.get(Role, user.role)
        if row is not None:
            return bool(row.admin or row.see_family)
    return user.role in {UserRole.admin.value, UserRole.parent.value}


def require_user(request: Request, db: Session) -> User:
    user = user_from_request(request, db)
    if user is None:
        raise HTTPException(status_code=401, detail="Not authenticated")
    return user


def require_admin(request: Request, db: Session) -> User:
    user = require_user(request, db)
    if not is_admin(user, db):
        raise HTTPException(status_code=403, detail="Только администратор")
    return user


def wants_json(request: Request) -> bool:
    path = request.url.path
    if path.startswith(("/users", "/households", "/tasks", "/task-types", "/auth", "/events", "/presence", "/setup", "/openapi.json")):
        return True
    accept = request.headers.get("accept", "")
    return "application/json" in accept and "text/html" not in accept
