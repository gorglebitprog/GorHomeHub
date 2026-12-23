from datetime import date, datetime, timezone
from enum import Enum

from sqlalchemy import Boolean, Date, DateTime, ForeignKey, String, Text
from sqlalchemy.orm import Mapped, mapped_column, relationship

from app.db import Base


def utcnow() -> datetime:
    return datetime.now(timezone.utc)


class UserRole(str, Enum):
    admin = "admin"
    parent = "parent"
    member = "member"


class Role(Base):
    __tablename__ = "roles"

    code: Mapped[str] = mapped_column(String(20), primary_key=True)
    title: Mapped[str] = mapped_column(String(80))
    admin: Mapped[bool] = mapped_column(Boolean, default=False)
    see_family: Mapped[bool] = mapped_column(Boolean, default=False)
    system: Mapped[bool] = mapped_column(Boolean, default=False)


class TaskStatus(str, Enum):
    open = "open"
    review = "review"
    done = "done"
    confirmed = "confirmed"


class TaskImportance(str, Enum):
    low = "low"
    normal = "normal"
    high = "high"


IMPORTANCE_LABELS = {
    TaskImportance.low.value: "низкая",
    TaskImportance.normal.value: "обычная",
    TaskImportance.high.value: "высокая",
}


def task_visible(assignee_id: int | None, created_by_id: int | None, user_id: int | None) -> bool:
    if assignee_id is None:
        return True
    if user_id is None:
        return False
    return assignee_id == user_id or created_by_id == user_id


def importance_rank(value: str | None) -> int:
    return {TaskImportance.high.value: 0, TaskImportance.normal.value: 1, TaskImportance.low.value: 2}.get(
        value or TaskImportance.normal.value,
        1,
    )


class EventKind(str, Enum):
    birthday = "birthday"
    pickup = "pickup"
    vacation = "vacation"
    other = "other"


class TaskType(Base):
    __tablename__ = "task_types"

    id: Mapped[int] = mapped_column(primary_key=True)
    title: Mapped[str] = mapped_column(String(40), unique=True)
    color: Mapped[str] = mapped_column(String(7), default="#9A3B12")
    sort_order: Mapped[int] = mapped_column(default=0, server_default="0")


class Household(Base):
    __tablename__ = "households"

    id: Mapped[int] = mapped_column(primary_key=True)
    name: Mapped[str] = mapped_column(String(100))
    created_at: Mapped[datetime] = mapped_column(DateTime, default=utcnow)

    users: Mapped[list["User"]] = relationship(back_populates="household")
    tasks: Mapped[list["Task"]] = relationship(back_populates="household")


class User(Base):
    __tablename__ = "users"

    id: Mapped[int] = mapped_column(primary_key=True)
    household_id: Mapped[int] = mapped_column(ForeignKey("households.id"))
    login: Mapped[str] = mapped_column(String(50), unique=True, index=True)
    display_name: Mapped[str] = mapped_column(String(100))
    role: Mapped[str] = mapped_column(String(20), default=UserRole.member.value)
    password_hash: Mapped[str] = mapped_column(String(200))
    wifi_mac: Mapped[str | None] = mapped_column(String(32), nullable=True)
    created_at: Mapped[datetime] = mapped_column(DateTime, default=utcnow)

    household: Mapped[Household] = relationship(back_populates="users")
    assigned_tasks: Mapped[list["Task"]] = relationship(
        back_populates="assignee",
        foreign_keys="Task.assignee_id",
    )
    sessions: Mapped[list["AuthSession"]] = relationship(back_populates="user")


class Task(Base):
    __tablename__ = "tasks"

    id: Mapped[int] = mapped_column(primary_key=True)
    household_id: Mapped[int] = mapped_column(ForeignKey("households.id"))
    title: Mapped[str] = mapped_column(String(200))
    description: Mapped[str | None] = mapped_column(Text, nullable=True)
    assignee_id: Mapped[int | None] = mapped_column(ForeignKey("users.id"), nullable=True)
    created_by_id: Mapped[int | None] = mapped_column(ForeignKey("users.id"), nullable=True)
    status: Mapped[str] = mapped_column(String(20), default=TaskStatus.open.value)
    importance: Mapped[str] = mapped_column(
        String(20),
        default=TaskImportance.normal.value,
        server_default="'normal'",
    )
    needs_control: Mapped[bool] = mapped_column(Boolean, default=False, server_default="0")
    repeat_rule: Mapped[str] = mapped_column(String(20), default="", server_default="''")
    repeat_days: Mapped[str] = mapped_column(String(20), default="", server_default="''")
    archived: Mapped[bool] = mapped_column(Boolean, default=False, server_default="0")
    type_id: Mapped[int | None] = mapped_column(ForeignKey("task_types.id"), nullable=True)
    due_at: Mapped[datetime | None] = mapped_column(DateTime, nullable=True)
    created_at: Mapped[datetime] = mapped_column(DateTime, default=utcnow)
    updated_at: Mapped[datetime] = mapped_column(DateTime, default=utcnow, onupdate=utcnow)

    household: Mapped[Household] = relationship(back_populates="tasks")
    assignee: Mapped[User | None] = relationship(
        back_populates="assigned_tasks",
        foreign_keys=[assignee_id],
    )
    creator: Mapped[User | None] = relationship(foreign_keys=[created_by_id])
    task_type: Mapped["TaskType | None"] = relationship()

    def repeat_label(self) -> str:
        if self.repeat_rule == "daily":
            return "каждый день"
        if self.repeat_rule != "weekly":
            return ""
        names = ("Пн", "Вт", "Ср", "Чт", "Пт", "Сб", "Вс")
        picked = []
        for piece in (self.repeat_days or "").split(","):
            if piece.isdigit() and 1 <= int(piece) <= 7:
                picked.append(names[int(piece) - 1])
        return " ".join(picked)

    def apply_status(self, status: str) -> None:
        self.status = status
        self.archived = status in {TaskStatus.done.value, TaskStatus.confirmed.value}

    def status_change_error(self, actor_id: int | None, status: str) -> str | None:
        if self.archived:
            return "Задача уже в архиве"
        if self.needs_control:
            if status == TaskStatus.review.value:
                if self.status != TaskStatus.open.value:
                    return "На проверку можно отправить только открытую задачу"
                if self.assignee_id is not None and actor_id != self.assignee_id:
                    return "На проверку отправляет исполнитель"
                return None
            if status in {TaskStatus.done.value, TaskStatus.confirmed.value}:
                if actor_id is None or actor_id != self.created_by_id:
                    return "В архив отправляет создатель задачи"
                return None
            return None
        if status == TaskStatus.review.value:
            return "У этой задачи нет контроля"
        if status in {TaskStatus.done.value, TaskStatus.confirmed.value}:
            allowed = {self.created_by_id, self.assignee_id} - {None}
            if allowed and actor_id not in allowed:
                return "Сделано может отметить исполнитель или автор"
        return None

    def remind_error(self, actor_id: int | None) -> str | None:
        if self.archived or self.status != TaskStatus.open.value:
            return "Напомнить можно только по открытой задаче"
        if self.assignee_id is None:
            return "У задачи нет исполнителя"
        if actor_id is None or actor_id == self.assignee_id:
            return "Нельзя напомнить себе"
        if self.created_by_id != actor_id:
            return "Напоминает автор задачи"
        return None

    @property
    def created_by_name(self) -> str | None:
        creator = self.creator
        if creator is None:
            return None
        return creator.display_name


class AuthSession(Base):
    __tablename__ = "sessions"

    id: Mapped[int] = mapped_column(primary_key=True)
    token: Mapped[str] = mapped_column(String(64), unique=True, index=True)
    user_id: Mapped[int] = mapped_column(ForeignKey("users.id"))
    created_at: Mapped[datetime] = mapped_column(DateTime, default=utcnow)

    user: Mapped[User] = relationship(back_populates="sessions")


class CalendarEvent(Base):
    __tablename__ = "events"

    id: Mapped[int] = mapped_column(primary_key=True)
    household_id: Mapped[int] = mapped_column(ForeignKey("households.id"))
    title: Mapped[str] = mapped_column(String(200))
    kind: Mapped[str] = mapped_column(String(20), default=EventKind.other.value)
    start_date: Mapped[date] = mapped_column(Date)
    end_date: Mapped[date | None] = mapped_column(Date, nullable=True)
    yearly: Mapped[bool] = mapped_column(Boolean, default=False)
    person_id: Mapped[int | None] = mapped_column(ForeignKey("users.id"), nullable=True)
    notes: Mapped[str | None] = mapped_column(Text, nullable=True)
    created_at: Mapped[datetime] = mapped_column(DateTime, default=utcnow)

    person: Mapped[User | None] = relationship()


class AppSetting(Base):
    __tablename__ = "app_settings"

    key: Mapped[str] = mapped_column(String(80), primary_key=True)
    value: Mapped[str] = mapped_column(Text, default="")


class PresenceMemberState(Base):
    __tablename__ = "presence_state"

    user_id: Mapped[int] = mapped_column(ForeignKey("users.id"), primary_key=True)
    home: Mapped[bool] = mapped_column(Boolean, default=False)
    updated_at: Mapped[datetime] = mapped_column(DateTime, default=utcnow, onupdate=utcnow)


class TaskNotice(Base):
    __tablename__ = "task_notices"

    id: Mapped[int] = mapped_column(primary_key=True)
    user_id: Mapped[int] = mapped_column(ForeignKey("users.id"))
    task_id: Mapped[int] = mapped_column(ForeignKey("tasks.id"))
    title: Mapped[str] = mapped_column(String(200))
    from_name: Mapped[str] = mapped_column(String(100), default="")
    kind: Mapped[str] = mapped_column(String(20), default="done")
    created_at: Mapped[datetime] = mapped_column(DateTime, default=utcnow)


class TaskReminder(Base):
    __tablename__ = "task_reminders"

    id: Mapped[int] = mapped_column(primary_key=True)
    task_id: Mapped[int] = mapped_column(ForeignKey("tasks.id"))
    assignee_id: Mapped[int] = mapped_column(ForeignKey("users.id"))
    title: Mapped[str] = mapped_column(String(200))
    from_name: Mapped[str] = mapped_column(String(100), default="")
    created_at: Mapped[datetime] = mapped_column(DateTime, default=utcnow)


class ArrivalEvent(Base):
    __tablename__ = "arrivals"

    id: Mapped[int] = mapped_column(primary_key=True)
    user_id: Mapped[int] = mapped_column(ForeignKey("users.id"))
    display_name: Mapped[str] = mapped_column(String(100))
    created_at: Mapped[datetime] = mapped_column(DateTime, default=utcnow)
