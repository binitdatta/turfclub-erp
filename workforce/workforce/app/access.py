"""Who may see and decide what. The rules, in one place:

* An approval is decided by a person holding its required role (e.g. PROCUREMENT_MANAGE for the replenisher, AR_MANAGE
  for the collections officer). TC_ADMIN holds every MANAGE role (Keycloak composite), so escalations reach it.
  TC_AUDITOR sees everything and decides nothing.
* An employee's runs, actions and letters are visible to its approvers, its view roles, TC_ADMIN and TC_AUDITOR.
* Switching an employee on or off is TC_ADMIN only; "Run now" is its approvers and TC_ADMIN.
* The usage and cost dashboard is TC_ADMIN / TC_AUDITOR, as in TurfBot.
"""
from __future__ import annotations

from flask import abort, current_app

from .auth.session import User


def engine():
    return current_app.extensions["workforce.engine"]


def store():
    return engine().store


def db():
    return current_app.extensions["workforce.db"]


def roster():
    return engine().roster


def cfg():
    return current_app.config["WORKFORCE"]


def visible_codes(user: User | None) -> list[str]:
    return [e.code for e in roster().values() if e.visible_to(user)]


def require_visible(user: User | None, code: str) -> None:
    if code not in roster() or code not in visible_codes(user):
        abort(404 if code not in roster() else 403)


def decidable_roles(user: User | None) -> list[str]:
    if user is None:
        return []
    return sorted({e.approver_role for e in roster().values() if user.has_any(e.approver_role)})


def pending_for(user: User | None) -> int:
    roles = decidable_roles(user)
    if not roles:
        return 0
    marks = ", ".join(["%s"] * len(roles))
    try:
        return int(db().scalar(f"SELECT COUNT(*) AS n FROM approval WHERE status = 'PENDING' AND required_role IN ({marks})",
                               roles) or 0)
    except Exception:  # noqa: BLE001 - the badge must never break a page
        return 0
