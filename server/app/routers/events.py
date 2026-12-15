from datetime import date

from fastapi import APIRouter, Depends, HTTPException
from pydantic import BaseModel, Field
from sqlalchemy.orm import Session

from app.db import get_db
from app.models import CalendarEvent, EventKind, Household, User
from app.seed import seed_default_household

router = APIRouter(prefix="/events", tags=["events"])


class EventIn(BaseModel):
    title: str = Field(min_length=1, max_length=200)
    start_date: date
    notes: str | None = None
    household_id: int | None = None
    kind: str = "other"
    person_id: int | None = None


class EventOut(BaseModel):
    id: int
    household_id: int
    title: str
    kind: str
    start_date: date
    end_date: date | None
    yearly: bool
    person_id: int | None
    notes: str | None
    next_date: date

    model_config = {"from_attributes": True}


def next_date(event: CalendarEvent, today: date | None = None) -> date:
    today = today or date.today()
    start = event.start_date
    if not event.yearly:
        return start
    try:
        candidate = start.replace(year=today.year)
    except ValueError:
        candidate = start.replace(year=today.year, day=28)
    if candidate < today:
        try:
            candidate = start.replace(year=today.year + 1)
        except ValueError:
            candidate = start.replace(year=today.year + 1, day=28)
    return candidate


def to_out(event: CalendarEvent) -> EventOut:
    return EventOut(
        id=event.id,
        household_id=event.household_id,
        title=event.title,
        kind=event.kind,
        start_date=event.start_date,
        end_date=event.end_date,
        yearly=bool(event.yearly),
        person_id=event.person_id,
        notes=event.notes,
        next_date=next_date(event),
    )


@router.get("", response_model=list[EventOut])
def list_events(db: Session = Depends(get_db)) -> list[EventOut]:
    rows = db.query(CalendarEvent).order_by(CalendarEvent.start_date, CalendarEvent.id).all()
    return [to_out(row) for row in rows]


@router.post("", response_model=EventOut, status_code=201)
def create_event(body: EventIn, db: Session = Depends(get_db)) -> EventOut:
    household = (
        db.get(Household, body.household_id)
        if body.household_id
        else seed_default_household(db)
    )
    if household is None:
        raise HTTPException(status_code=404, detail="Household not found")
    birthday = body.kind.strip().lower() == EventKind.birthday.value
    person_id = body.person_id
    if person_id is not None:
        person = db.get(User, person_id)
        if person is None or person.household_id != household.id:
            raise HTTPException(status_code=400, detail="Такого человека нет")
    event = CalendarEvent(
        household_id=household.id,
        title=body.title.strip(),
        kind=EventKind.birthday.value if birthday else EventKind.other.value,
        start_date=body.start_date,
        end_date=None,
        yearly=birthday,
        person_id=person_id,
        notes=(body.notes or "").strip() or None,
    )
    db.add(event)
    db.commit()
    db.refresh(event)
    return to_out(event)


@router.delete("/{event_id}")
def delete_event(event_id: int, db: Session = Depends(get_db)) -> dict[str, str]:
    event = db.get(CalendarEvent, event_id)
    if event is None:
        raise HTTPException(status_code=404, detail="Event not found")
    db.delete(event)
    db.commit()
    return {"status": "ok"}
