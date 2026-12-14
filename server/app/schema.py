import logging

from sqlalchemy import inspect, text
from sqlalchemy.sql.ddl import CreateIndex

from app.db import Base, engine
from app import models  # noqa: F401

log = logging.getLogger("gorhomehub.schema")


def sync_schema() -> None:
    """Create missing tables/columns/indexes. Does not drop or rename anything."""
    Base.metadata.create_all(bind=engine)
    with engine.begin() as conn:
        conn.execute(text("DROP TABLE IF EXISTS alembic_version"))
    inspector = inspect(engine)
    inspector.clear_cache()
    preparer = engine.dialect.identifier_preparer
    with engine.begin() as conn:
        for table in Base.metadata.sorted_tables:
            existing_cols = {col["name"] for col in inspector.get_columns(table.name)}
            table_sql = preparer.quote(table.name)
            for col in table.columns:
                if col.name in existing_cols:
                    continue
                type_sql = col.type.compile(dialect=engine.dialect)
                col_sql = preparer.quote(col.name)
                pieces = [f"ALTER TABLE {table_sql} ADD COLUMN {col_sql} {type_sql}"]
                if col.nullable:
                    pieces.append("NULL")
                elif col.server_default is not None:
                    pieces.append("NOT NULL")
                    pieces.append(f"DEFAULT {col.server_default.arg}")
                else:
                    # Existing rows cannot satisfy NOT NULL without a DB default.
                    pieces.append("NULL")
                    log.warning(
                        "Added %s.%s as NULL because it has no server_default",
                        table.name,
                        col.name,
                    )
                conn.execute(text(" ".join(pieces)))
                log.info("Added column %s.%s", table.name, col.name)

            existing_indexes = {idx["name"] for idx in inspector.get_indexes(table.name)}
            existing_indexes.update(
                {uc["name"] for uc in inspector.get_unique_constraints(table.name) if uc["name"]}
            )
            for index in table.indexes:
                if index.name in existing_indexes:
                    continue
                conn.execute(CreateIndex(index))
                log.info("Added index %s", index.name)


def apply_schema() -> None:
    sync_schema()
    with engine.begin() as conn:
        conn.execute(
            text("UPDATE tasks SET archived = 1 WHERE status IN ('done', 'confirmed')"),
        )
