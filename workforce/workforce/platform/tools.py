"""Read tools for the AI employees: the same @tool shape as TurfBot, but scoped to one employee.

Each employee declares its own Toolbox in employees/<name>/tools.py, so the model is only ever offered the lookups that
employee's job needs, and every call goes out with that employee's service account (ctx.api). Tools only READ - an
employee changes the ERP solely through its deterministic executor after the policy (and, where required, a person)
has approved the action.
"""
from __future__ import annotations

import re
from dataclasses import dataclass, field
from datetime import date
from typing import Any, Callable


class ToolInputError(ValueError):
    """Bad arguments from the model - sent back to it so it can correct itself."""


@dataclass
class ToolContext:
    api: Any                 # ApiClient of this employee's service account
    cfg: Any
    db: Any                  # Database (workforce schema) - for "what did I already do" lookups
    employee_code: str
    today: date
    run_id: int | None = None
    request_id: str | None = None

    def get(self, module: str, path: str, **params) -> Any:
        return self.api.get(module, path, params, self.request_id)

    def post(self, module: str, path: str, body: dict[str, Any]) -> Any:
        return self.api.post(module, path, body, self.request_id)


@dataclass(frozen=True)
class ToolSpec:
    name: str
    module: str
    description: str
    fn: Callable[..., Any]
    properties: dict[str, Any] = field(default_factory=dict)
    required: tuple[str, ...] = ()

    def anthropic_schema(self) -> dict[str, Any]:
        """The Messages API tool format: name, description, input_schema (JSON Schema)."""
        return {"name": self.name, "description": self.description,
                "input_schema": {"type": "object", "properties": self.properties, "required": list(self.required)}}


class Toolbox:
    """The read tools of one AI employee."""

    def __init__(self, employee_code: str):
        self.employee_code = employee_code
        self.specs: dict[str, ToolSpec] = {}

    def tool(self, name: str, module: str, description: str, properties: dict | None = None, required: tuple[str, ...] = ()):
        def decorator(fn):
            if name in self.specs:
                raise RuntimeError(f"Duplicate tool {name} for {self.employee_code}")
            self.specs[name] = ToolSpec(name, module, " ".join(description.split()), fn, properties or {}, required)
            return fn
        return decorator

    def list(self) -> list[ToolSpec]:
        return sorted(self.specs.values(), key=lambda t: t.name)

    def get(self, name: str) -> ToolSpec | None:
        return self.specs.get(name)


# ----------------------------------------------------------------------------- argument helpers (as in TurfBot)

def s(kind: str, desc: str, **extra) -> dict[str, Any]:
    return {"type": kind, "description": desc, **extra}


DATE = s("string", "ISO date YYYY-MM-DD", format="date")
ID = s("integer", "Numeric id")


def as_date(value: Any, name: str) -> str | None:
    if value in (None, ""):
        return None
    try:
        return date.fromisoformat(str(value)[:10]).isoformat()
    except ValueError as e:
        raise ToolInputError(f"{name} must be an ISO date (YYYY-MM-DD), got {value!r}") from e


def as_int(value: Any, name: str, required: bool = False) -> int | None:
    if value in (None, ""):
        if required:
            raise ToolInputError(f"{name} is required")
        return None
    try:
        return int(value)
    except (TypeError, ValueError) as e:
        raise ToolInputError(f"{name} must be a whole number, got {value!r}") from e


def upper(value: Any) -> str | None:
    return str(value).strip().upper() if value not in (None, "") else None


def norm(text: Any) -> str:
    return re.sub(r"[^a-z0-9]+", " ", str(text or "").lower()).strip()


def matches(query: str | None, *fields: Any) -> bool:
    """Every word of the query appears somewhere in the fields (case and punctuation ignored)."""
    if not query:
        return True
    hay = " ".join(norm(f) for f in fields if f is not None)
    return all(word in hay for word in norm(query).split())
