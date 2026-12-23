from sqlalchemy.orm import Session

from app.models import Household, Role, TaskType

DEFAULT_TASK_TYPES = (
    ("семья", "#3F6B45", 1),
    ("дом", "#9A3B12", 2),
    ("машина", "#2F5D8C", 3),
    ("гараж", "#8A6230", 4),
)


def seed_task_types(db: Session) -> None:
    if db.query(TaskType).count():
        return
    for title, color, order in DEFAULT_TASK_TYPES:
        db.add(TaskType(title=title, color=color, sort_order=order))
    db.commit()


def seed_roles(db: Session) -> None:
    defaults = [
        ("admin", "Админ", True, True, True),
        ("parent", "Родитель", False, True, True),
        ("member", "Член семьи", False, False, True),
        ("child", "Ребенок", False, False, True),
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
        elif code == "child" and (
            row.title != title
            or row.admin != admin
            or row.see_family != see_family
            or not row.system
        ):
            row.title = title
            row.admin = admin
            row.see_family = see_family
            row.system = system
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
    seed_task_types(db)
    return seed_default_household(db)
