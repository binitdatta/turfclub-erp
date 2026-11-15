"""The signed-in user, kept in Flask's signed session cookie, and the access decorators."""
from __future__ import annotations

import functools
from dataclasses import dataclass, field
from typing import Any, Callable

from flask import abort, jsonify, redirect, request, session, url_for


@dataclass(frozen=True)
class User:
    username: str
    name: str
    email: str | None
    roles: frozenset[str] = field(default_factory=frozenset)

    def has_any(self, *roles: str) -> bool:
        return any(r in self.roles for r in roles)

    @property
    def is_admin(self) -> bool:
        return "TC_ADMIN" in self.roles

    @property
    def is_auditor_or_admin(self) -> bool:
        return self.has_any("TC_ADMIN", "TC_AUDITOR")

    def to_session(self) -> dict[str, Any]:
        return {"username": self.username, "name": self.name, "email": self.email, "roles": sorted(self.roles)}

    @staticmethod
    def from_session(data: dict[str, Any] | None) -> "User | None":
        if not data or not data.get("username"):
            return None
        return User(data["username"], data.get("name") or data["username"], data.get("email"), frozenset(data.get("roles") or []))


ERP_ROLE_PREFIXES = ("CORE_", "GL_", "HORSE_", "PARTICIPANT_", "RACING_", "WAGERING_", "PRIZE_", "MEMBERSHIP_",
                     "HOSPITALITY_", "INVENTORY_", "PROCUREMENT_", "AP_", "AR_", "TREASURY_", "TC_")


def roles_from_claims(claims: dict[str, Any]) -> frozenset[str]:
    """The realm's flat `roles` claim (realm-roles-flat mapper), falling back to realm_access.roles.
    Keycloak expands composites, so TC_ADMIN arrives with every MANAGE and VIEW role."""
    raw = claims.get("roles")
    if not isinstance(raw, list):
        raw = (claims.get("realm_access") or {}).get("roles") or []
    return frozenset(r for r in raw if isinstance(r, str) and r.startswith(ERP_ROLE_PREFIXES))


def current_user() -> User | None:
    return User.from_session(session.get("user"))


def login_required(view: Callable) -> Callable:
    @functools.wraps(view)
    def wrapper(*args, **kwargs):
        if current_user() is None:
            if request.path.startswith("/api/"):
                return jsonify(error="unauthenticated", message="Your session has ended. Please sign in again."), 401
            return redirect(url_for("auth.login", next=request.full_path.rstrip("?")))
        return view(*args, **kwargs)
    return wrapper


def roles_required(*roles: str) -> Callable:
    def decorator(view: Callable) -> Callable:
        @functools.wraps(view)
        @login_required
        def wrapper(*args, **kwargs):
            if not current_user().has_any(*roles):
                abort(403)
            return view(*args, **kwargs)
        return wrapper
    return decorator
