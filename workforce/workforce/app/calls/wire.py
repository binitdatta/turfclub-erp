"""Everything on the wire for one run: the Claude calls (api_exchange) and the ERP / Keycloak calls (http_exchange) as
ONE timeline, in the order they went out - plus the plain-English labels the pages use ("Inventory Control",
"tool price_history", "prepare() - building the worklist")."""
from __future__ import annotations

from typing import Any
from urllib.parse import urlsplit

from ...config import MODULES
from ..access import cfg, db

PHASES = {
    "watch": "the watch (before the run)",
    "prepare": "prepare() - building the worklist",
    "plan": "plan() - the policy",
    "request_approvals": "worklist re-read after asking",
    "report": "worklist re-read after acting",
}


def has_wire() -> bool:
    """True when database/sql/35 is applied (http_exchange exists)."""
    try:
        return bool(db().scalar("SELECT COUNT(*) AS n FROM information_schema.tables WHERE table_schema = DATABASE() "
                                "AND table_name = 'http_exchange'"))
    except Exception:  # noqa: BLE001
        return False


def where(kind: str, url: str) -> str:
    """Who the workforce talked to: Claude Messages API, Keycloak, or the ERP service by its name."""
    if kind == "CLAUDE":
        return "Claude Messages API"
    if kind == "KEYCLOAK":
        return "Keycloak"
    for code, (_, name) in MODULES.items():
        base = cfg().module_url(code)
        if url.startswith(base + "/") or url == base:
            return name
    return urlsplit(url).netloc or "?"


def module_of(url: str) -> str | None:
    for code in MODULES:
        base = cfg().module_url(code)
        if url.startswith(base + "/"):
            return code
    return None


def short_path(kind: str, url: str) -> str:
    """The path (and query) without scheme and host - what a learner reads."""
    parts = urlsplit(url)
    path = parts.path
    if kind == "ERP":
        code = module_of(url)
        if code:
            path = url[len(cfg().module_url(code)):].split("?")[0]
    return path + (f"?{parts.query}" if parts.query else "")


def step_label(row: dict) -> str:
    if row["kind"] == "CLAUDE":
        retry = f" (retry {row['attempt']})" if (row.get("attempt") or 1) > 1 else ""
        return f"Claude round {row['round_no']}{retry}"
    if row["kind"] == "KEYCLOAK":
        return "service-account token" if row["method"] == "POST" else "Keycloak discovery"
    if row.get("tool_name"):
        return f"tool {row['tool_name']}"
    if row.get("action_key"):
        return f"executor: {row['action_key']}"
    return PHASES.get(row.get("phase") or "", row.get("phase") or "")


def link(row: dict) -> str:
    return f"/api-calls/{row['id']}" if row["kind"] == "CLAUDE" else f"/http-calls/{row['id']}"


def decorate(rows: list[dict]) -> list[dict]:
    for r in rows:
        r["where"] = where(r["kind"], r["url"])
        r["path"] = short_path(r["kind"], r["url"])
        r["step"] = step_label(r)
        r["href"] = link(r)
    return rows


def timeline(run_id: int) -> list[dict]:
    """Every captured HTTP call of a run, oldest first, with its offset from the first one."""
    rows = db().query(
        "SELECT 'CLAUDE' AS kind, id, started_at, method, url, status_code, request_bytes, response_bytes, duration_ms, "
        "round_no, attempt, NULL AS phase, NULL AS tool_name, NULL AS tool_use_id, NULL AS action_key, error "
        "FROM api_exchange WHERE run_id = %s", (run_id,))
    if has_wire():
        rows += db().query(
            "SELECT target AS kind, id, started_at, method, url, status_code, request_bytes, response_bytes, duration_ms, "
            "NULL AS round_no, NULL AS attempt, phase, tool_name, tool_use_id, action_key, error "
            "FROM http_exchange WHERE run_id = %s", (run_id,))
    rows.sort(key=lambda r: (r["started_at"], 0 if r["kind"] == "CLAUDE" else 1, r["id"]))
    first = rows[0]["started_at"] if rows else None
    for i, r in enumerate(rows):
        r["no"] = i + 1
        r["offset_ms"] = int((r["started_at"] - first).total_seconds() * 1000) if first else 0
    return decorate(rows)


class WireQuery(list):
    """The query parameters of a URL, in order, as (name, value) pairs."""

    def __init__(self, url: str):
        from urllib.parse import parse_qsl
        super().__init__(parse_qsl(urlsplit(url).query, keep_blank_values=True))


def claims_summary(claims: dict | None) -> list[tuple[str, Any]]:
    """The claims a learner should look at first, in plain words."""
    if not claims:
        return []
    p = claims.get("payload") or {}
    out = [("Calls as (preferred_username)", p.get("preferred_username")), ("Keycloak client (azp)", p.get("azp")),
           ("Realm roles", ", ".join((p.get("realm_access") or {}).get("roles") or []) or None),
           ("Client roles", "; ".join(f"{k}: {', '.join(v.get('roles') or [])}"
                                      for k, v in (p.get("resource_access") or {}).items()) or None),
           ("Issued by (iss)", p.get("iss")), ("Subject (sub)", p.get("sub")), ("Scope", p.get("scope")),
           ("Signed with", (claims.get("header") or {}).get("alg"))]
    return [(k, v) for k, v in out if v]
