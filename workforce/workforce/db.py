"""MySQL access (PyMySQL) for the workforce schema - one short connection per unit of work.

The engine runs both inside the web process and in the stand-alone worker (no Flask app there), so the database is
an object built from the Config and handed to whoever needs it, rather than a Flask-only helper.
"""
from __future__ import annotations

import contextlib
import json
from datetime import date, datetime
from decimal import Decimal
from typing import Any, Iterator

import pymysql
import pymysql.cursors


class Database:
    def __init__(self, cfg):
        self.cfg = cfg

    def raw_connection(self, autocommit: bool = False) -> pymysql.connections.Connection:
        c = self.cfg
        return pymysql.connect(host=c.MYSQL_HOST, port=c.MYSQL_PORT, user=c.MYSQL_USER, password=c.MYSQL_PASSWORD,
                               database=c.MYSQL_DATABASE, charset="utf8mb4", autocommit=autocommit,
                               cursorclass=pymysql.cursors.DictCursor, init_command="SET time_zone = '+00:00'")

    @contextlib.contextmanager
    def connect(self) -> Iterator[pymysql.connections.Connection]:
        conn = self.raw_connection()
        try:
            yield conn
            conn.commit()
        except Exception:
            conn.rollback()
            raise
        finally:
            conn.close()

    def query(self, sql: str, args: tuple | list | dict | None = None) -> list[dict[str, Any]]:
        with self.connect() as conn, conn.cursor() as cur:
            cur.execute(sql, args)
            return list(cur.fetchall())

    def one(self, sql: str, args: tuple | list | dict | None = None) -> dict[str, Any] | None:
        rows = self.query(sql, args)
        return rows[0] if rows else None

    def scalar(self, sql: str, args: tuple | list | dict | None = None) -> Any:
        row = self.one(sql, args)
        return next(iter(row.values())) if row else None

    def execute(self, sql: str, args: tuple | list | dict | None = None) -> int:
        """Runs an INSERT / UPDATE and returns the new id (INSERT) or the number of affected rows."""
        with self.connect() as conn, conn.cursor() as cur:
            affected = cur.execute(sql, args)
            return cur.lastrowid or affected

    def update(self, sql: str, args: tuple | list | dict | None = None) -> int:
        """Runs an UPDATE and returns the number of affected rows (never a last insert id)."""
        with self.connect() as conn, conn.cursor() as cur:
            return cur.execute(sql, args)


def to_json(value: Any) -> str:
    return json.dumps(value, default=_default, ensure_ascii=False)


def from_json(value: Any, default: Any = None) -> Any:
    if value in (None, ""):
        return default
    if isinstance(value, (dict, list)):
        return value
    try:
        return json.loads(value)
    except (TypeError, ValueError):
        return default


def _default(o: Any):
    if isinstance(o, Decimal):
        return float(o)
    if isinstance(o, (datetime, date)):
        return o.isoformat()
    return str(o)
