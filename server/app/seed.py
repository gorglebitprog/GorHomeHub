from sqlalchemy.orm import Session

from app.models import Household, Role


def seed_roles(db: Session) -> None:
    defaults = [
        ("admin", "Админ", True, True, True),
        ("parent", "Родитель", False, True, True),
        ("member", "Член семьи", False, False, True),
    ]
    changed = False
    for code, title, admin, see_family, system in defaults:
        row = db.get(Role, code)
        if row is None:
            db.add(
                Role(
                    code=code,
                    title=title,
                    admin=admin,
                    see_family=see_family,
                    system=system,
                )
            )
            changed = True
    if changed:
        db.commit()


def seed_default_household(db: Session) -> Household:
    household = db.query(Household).order_by(Household.id).first()
    if household is not None:
        return household
    household = Household(name="Семья")
    db.add(household)
    db.commit()
    db.refresh(household)
    return household


def seed_defaults(db: Session) -> Household:
    seed_roles(db)
    return seed_default_household(db)
