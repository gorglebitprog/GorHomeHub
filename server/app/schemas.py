from datetime import datetime

from pydantic import BaseModel, Field

from app.models import TaskImportance, TaskStatus


class HouseholdOut(BaseModel):
    id: int
    name: str
    created_at: datetime

    model_config = {"from_attributes": True}


class UserCreate(BaseModel):
    login: str = Field(min_length=2, max_length=50)
    display_name: str = Field(min_length=1, max_length=100)
    role: str = "member"
    password: str = Field(min_length=4, max_length=100)
    household_id: int | None = None
    wifi_mac: str | None = None


class UserOut(BaseModel):
    id: int
    household_id: int
    login: str
    display_name: str
    role: str
    wifi_mac: str | None = None
    created_at: datetime

    model_config = {"from_attributes": True}


class TaskCreate(BaseModel):
    title: str = Field(min_length=1, max_length=200)
    description: str | None = None
    assignee_id: int | None = None
    due_at: datetime | None = None
    household_id: int | None = None
    importance: TaskImportance = TaskImportance.normal
    needs_control: bool = False
    repeat_rule: str = ""
    repeat_days: str = ""
    type_id: int | None = None


class TaskUpdate(BaseModel):
    title: str | None = Field(default=None, min_length=1, max_length=200)
    description: str | None = None
    assignee_id: int | None = None
    status: TaskStatus | None = None
    due_at: datetime | None = None
    importance: TaskImportance | None = None
    needs_control: bool | None = None
    repeat_rule: str | None = None
    repeat_days: str | None = None
    type_id: int | None = None


class TaskOut(BaseModel):
    id: int
    household_id: int
    title: str
    description: str | None
    assignee_id: int | None
    created_by_id: int | None = None
    created_by_name: str | None = None
    status: str
    importance: str = TaskImportance.normal.value
    needs_control: bool = False
    repeat_rule: str = ""
    repeat_days: str = ""
    archived: bool = False
    type_id: int | None = None
    due_at: datetime | None
    created_at: datetime
    updated_at: datetime

    model_config = {"from_attributes": True}
