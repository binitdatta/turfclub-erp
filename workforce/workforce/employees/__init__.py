"""The roster. Every AI employee is a sub-package with employee.py (its manifest and policy), tools.py (its read tools)
and prompt.md (its job description for the model). Adding an employee = adding a folder and listing it here."""
from __future__ import annotations

from .base import Employee


def load_roster() -> dict[str, Employee]:
    from .collections_officer.employee import EMPLOYEE as collections
    from .replenisher.employee import EMPLOYEE as replenisher

    roster = [replenisher, collections]
    return {e.code: e for e in roster}
