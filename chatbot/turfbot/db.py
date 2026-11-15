"""MySQL access (PyMySQL) for the chatbot schema - one short connection per unit of work."""
from __future__ import annotations

import contextlib
import json
from decimal import Decimal
from typing import Any, Iterator

import pymysql
import pymysql.cursors
from flask import current_app


@contextlib.contextmanager
def connect(config=None) -> Iterator[pymysql.connections.Connection]:
    cfg = config or current_app.config["TURFBOT"]
    conn = pymysql.connect(host=cfg.MYSQL_HOST, port=cfg.MYSQL_PORT, user=cfg.MYSQL_USER, password=cfg.MYSQL_PASSWORD,
                           database=cfg.MYSQL_DATABASE, charset="utf8mb4", autocommit=False,
                           cursorclass=pymysql.cursors.DictCursor, init_command="SET time_zone = '+00:00'")
    try:
        yield conn
        conn.commit()
    except Exception:
        conn.rollback()
        raise
    finally:
        conn.close()


def query(sql: str, args: tuple | list | None = None) -> list[dict[str, Any]]:
    with connect() as conn, conn.cursor() as cur:
        cur.execute(sql, args)
        return list(cur.fetchall())


def one(sql: str, args: tuple | list | None = None) -> dict[str, Any] | None:
    rows = query(sql, args)
    return rows[0] if rows else None


def execute(sql: str, args: tuple | list | None = None) -> int:
    """Runs an INSERT / UPDATE and returns the new id (INSERT) or the affected rows."""
    with connect() as conn, conn.cursor() as cur:
        affected = cur.execute(sql, args)
        return cur.lastrowid or affected


def to_json(value: Any) -> str:
    return json.dumps(value, default=_default, ensure_ascii=False)


def _default(o: Any):
    if isinstance(o, Decimal):
        return float(o)
    return str(o)
