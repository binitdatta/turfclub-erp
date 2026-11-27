"""The roster. Every AI employee is a sub-package with employee.py (its manifest and policy), tools.py (its read tools)
and prompt.md (its job description for the model). Adding an employee = adding a folder and listing it here."""
from __future__ import annotations

from .base import Employee


def load_roster() -> dict[str, Employee]:
    from .ap_clerk.employee import EMPLOYEE as ap_clerk
    from .collections_officer.employee import EMPLOYEE as collections
    from .events_coordinator.employee import EMPLOYEE as events
    from .licensing_officer.employee import EMPLOYEE as licensing
    from .membership_officer.employee import EMPLOYEE as membership
    from .reconciler.employee import EMPLOYEE as reconciler
    from .replenisher.employee import EMPLOYEE as replenisher
    from .steward_aide.employee import EMPLOYEE as steward_aide

    roster = [replenisher, collections, steward_aide, ap_clerk, reconciler, membership, licensing, events]
    return {e.code: e for e in roster}
