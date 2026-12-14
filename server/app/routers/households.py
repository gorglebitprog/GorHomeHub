from fastapi import APIRouter, Depends, HTTPException, Request
from pydantic import BaseModel, Field
from sqlalchemy.orm import Session

from app.auth import require_admin
from app.db import get_db
from app.models import Household
from app.schemas import HouseholdOut

router = APIRouter(prefix="/households", tags=["households"])


@router.get("", response_model=list[HouseholdOut])
def list_households(db: Session = Depends(get_db)) -> list[Household]:
    return db.query(Household).order_by(Household.id).all()


class HouseholdName(BaseModel):
    name: str = Field(min_length=1, max_length=100)


@router.patch("/{household_id}", response_model=HouseholdOut)
def rename_household(
    household_id: int,
    body: HouseholdName,
    request: Request,
    db: Session = Depends(get_db),
) -> Household:
    require_admin(request, db)
    household = db.get(Household, household_id)
    if household is None:
        raise HTTPException(status_code=404, detail="Household not found")
    name = body.name.strip()
    if not name:
        raise HTTPException(status_code=400, detail="Нужно название семьи")
    household.name = name
    db.commit()
    db.refresh(household)
    return household


@router.get("/{household_id}", response_model=HouseholdOut)
def get_household(household_id: int, db: Session = Depends(get_db)) -> Household:
    household = db.get(Household, household_id)
    if household is None:
        raise HTTPException(status_code=404, detail="Household not found")
    return household
