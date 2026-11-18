"""Jinja filters: club-time dates, "5 minutes ago", money, JSON."""
from __future__ import annotations

import json
from datetime import datetime, timezone
from decimal import Decimal
from typing import Any
from zoneinfo import ZoneInfo

from flask import Flask

STATUS_CLASS = {
    # runs
    "RUNNING": "primary", "WAITING_APPROVAL": "warning", "COMPLETED": "success", "NOTHING_TO_DO": "secondary",
    "FAILED": "danger",
    # approvals
    "PENDING": "warning", "APPROVED": "success", "REJECTED": "danger", "EXPIRED": "secondary",
    # actions
    "EXECUTING": "primary", "DONE": "success", "SKIPPED": "secondary",
    # modes
    "AUTO": "info", "APPROVAL": "warning", "SKIP": "secondary",
    # tool calls
    "OK": "success", "ERROR": "danger", "DENIED": "dark",
}


def register(app: Flask) -> None:
    tz = ZoneInfo(app.config["WORKFORCE"].CLUB_TIMEZONE)

    def local(value: Any) -> datetime | None:
        if not isinstance(value, datetime):
            return None
        aware = value if value.tzinfo else value.replace(tzinfo=timezone.utc)
        return aware.astimezone(tz)

    @app.template_filter("dt")
    def dt(value: Any, fmt: str = "%d %b %Y %H:%M") -> str:
        v = local(value)
        return v.strftime(fmt) if v else ("" if value is None else str(value))

    @app.template_filter("ago")
    def ago(value: Any) -> str:
        v = local(value)
        if v is None:
            return ""
        seconds = int((datetime.now(timezone.utc) - v).total_seconds())
        future = seconds < 0
        seconds = abs(seconds)
        for unit, size in (("day", 86400), ("hour", 3600), ("minute", 60)):
            if seconds >= size:
                n = seconds // size
                text = f"{n} {unit}{'s' if n != 1 else ''}"
                return f"in {text}" if future else f"{text} ago"
        return "in a moment" if future else "just now"

    @app.template_filter("money")
    def money(value: Any, places: int = 2) -> str:
        if value in (None, ""):
            return ""
        return f"${float(Decimal(str(value))):,.{places}f}"

    @app.template_filter("num")
    def num(value: Any) -> str:
        if value in (None, ""):
            return "0"
        f = float(value)
        return f"{int(f):,}" if f == int(f) else f"{f:,.3f}".rstrip("0").rstrip(".")

    @app.template_filter("pretty")
    def pretty(value: Any) -> str:
        if value in (None, ""):
            return ""
        if isinstance(value, (str, bytes)):
            try:
                value = json.loads(value)
            except ValueError:
                return value if isinstance(value, str) else value.decode()
        return json.dumps(value, indent=2, ensure_ascii=False, default=str)

    @app.template_filter("fromjson")
    def fromjson(value: Any) -> Any:
        if value in (None, ""):
            return None
        if isinstance(value, (dict, list)):
            return value
        try:
            return json.loads(value)
        except ValueError:
            return None

    @app.template_filter("status_class")
    def status_class(value: Any) -> str:
        return STATUS_CLASS.get(str(value), "secondary")

    @app.template_filter("label")
    def label(value: Any) -> str:
        return str(value or "").replace("_", " ").title()
