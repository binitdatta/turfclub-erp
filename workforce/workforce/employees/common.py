"""Small helpers shared by the AI employees: money, "what did I already do / what is waiting in the inbox", and the
letter pattern (the model writes the personal paragraph, code renders the facts, the mailer sends it, the engine records
it as a document). The model never decides an amount: amounts in a letter always come from the ERP."""
from __future__ import annotations

import re
from datetime import date, datetime
from decimal import ROUND_HALF_UP, Decimal
from typing import Any, Iterable

from ..db import from_json
from ..platform.mailer import MailError
from .base import ActionResult, EditError, EditField, ExecContext, PlannedAction


def d(value: Any) -> Decimal:
    try:
        return Decimal(str(value if value not in (None, "") else 0))
    except Exception:  # noqa: BLE001
        return Decimal(0)


def money(value: Any) -> float:
    return float(d(value).quantize(Decimal("0.01"), rounding=ROUND_HALF_UP))


def fmt(value: Any) -> str:
    amount = money(value)
    return f"-${-amount:,.2f}" if amount < 0 else f"${amount:,.2f}"


def iso_date(value: Any) -> date | None:
    if value in (None, ""):
        return None
    if isinstance(value, datetime):
        return value.date()
    if isinstance(value, date):
        return value
    try:
        return date.fromisoformat(str(value)[:10])
    except ValueError:
        return None


def pending_values(db, code: str, field: str) -> set[str]:
    """Values of one payload field over this employee's approvals still waiting in the inbox (as strings)."""
    out = set()
    for r in db.query("SELECT payload, edited_payload FROM approval WHERE employee_code = %s AND status = 'PENDING'", (code,)):
        p = from_json(r.get("edited_payload")) or from_json(r.get("payload")) or {}
        if p.get(field) not in (None, ""):
            out.add(str(p[field]))
    return out


def done_values(db, code: str, kind: str, field: str) -> set[str]:
    """Values of one request field over this employee's actions of a kind that were carried out (as strings)."""
    rows = db.query("SELECT request_json FROM action WHERE employee_code = %s AND kind = %s AND status = 'DONE'", (code, kind))
    out = set()
    for r in rows:
        p = from_json(r.get("request_json")) or {}
        if p.get(field) not in (None, ""):
            out.add(str(p[field]))
    return out


def cooling_down(db, code: str, field: str, days: int, kind: str | None = None,
                 modes: Iterable[str] = ("SKIPPED", "REJECTED", "EXPIRED")) -> set[str]:
    """Values of one request field over this employee's actions (of one kind, if given) in the last `days` days that were
    left, rejected or expired - so a run does not propose the same thing again (and pay for the model again) next time."""
    modes = list(modes)
    sql = ("SELECT request_json FROM action WHERE employee_code = %s AND created_at >= UTC_TIMESTAMP() - INTERVAL %s DAY "
           "AND mode IN (" + ",".join(["%s"] * len(modes)) + ")")
    params: list[Any] = [code, days, *modes]
    if kind:
        sql += " AND kind = %s"
        params.append(kind)
    rows = db.query(sql, tuple(params))
    out = set()
    for r in rows:
        p = from_json(r.get("request_json")) or {}
        if p.get(field) not in (None, ""):
            out.add(str(p[field]))
    return out


def recent_letters(db, code: str, days: int, kinds: Iterable[str] | None = None) -> dict[str, datetime]:
    """Latest letter per reference (party id, or the first entry of references_json when there is no party) within
    the last `days` days."""
    sql = ("SELECT party_id, references_json, created_at FROM document WHERE employee_code = %s "
           "AND created_at >= UTC_TIMESTAMP() - INTERVAL %s DAY")
    params: list[Any] = [code, days]
    kinds = list(kinds or [])
    if kinds:
        sql += " AND kind IN (" + ",".join(["%s"] * len(kinds)) + ")"
        params += kinds
    out: dict[str, datetime] = {}
    for r in db.query(sql, tuple(params)):
        refs = from_json(r.get("references_json")) or []
        keys = [str(r["party_id"])] if r.get("party_id") is not None else []
        keys += [str(x) for x in refs[:1]]
        for k in keys:
            if k not in out or r["created_at"] > out[k]:
                out[k] = r["created_at"]
    return out


AMOUNT = re.compile(r"\$\s?(\d{1,3}(?:,\d{3})+(?:\.\d{1,2})?|\d+(?:\.\d{1,2})?)")


def foreign_amounts(text: str, allowed: Iterable[Any]) -> list[str]:
    """Dollar amounts in the model's text that are not among the allowed figures."""
    ok = {money(a) for a in allowed if a is not None}
    return [m.group(0) for m in AMOUNT.finditer(text or "") if money(m.group(1).replace(",", "")) not in ok]


def clean(text: Any, limit: int) -> str:
    return (str(text or "")).replace("\r\n", "\n").strip()[:limit]


# ----------------------------------------------------------------------------- letters

def send_letter(ectx: ExecContext, action: PlannedAction, signer: str, label: str) -> ActionResult:
    """Sends payload subject/body to payload recipient and returns the document the engine records.
    Payload keys: recipient, subject, body, partyId (optional), partyName, amount (optional), references (optional)."""
    p = action.payload
    footer = f"\n\n--\nThis message was prepared by the club's {signer}"
    footer += f" and approved by {ectx.approved_by}." if ectx.approved_by else "."
    body = p["body"] + footer
    try:
        channel = ectx.mailer.send(p.get("recipient"), p["subject"], body)
    except MailError as e:
        return ActionResult("FAILED", error=str(e))
    return ActionResult("DONE", erp_reference=f"{label} to {p.get('recipient') or p.get('partyName')}",
                        response={"channel": channel},
                        document={"kind": action.kind, "party_id": p.get("partyId"), "party_name": p.get("partyName"),
                                  "recipient": p.get("recipient"), "subject": p["subject"], "body": body, "channel": channel,
                                  "amount": p.get("amount"), "references": p.get("references")})


def letter_fields(action: PlannedAction, help_text: str | None = None) -> list[EditField]:
    return [EditField("subject", "Subject", "text", action.payload.get("subject")),
            EditField("body", "Message", "textarea", action.payload.get("body"),
                      help=help_text or "The facts in this message come from the ERP - keep the figures as they are.")]


def apply_letter_edits(action: PlannedAction, form: dict[str, Any]) -> dict[str, Any]:
    subject = clean(form.get("subject"), 200)
    body = clean(form.get("body"), 20000)
    if not subject or not body:
        raise EditError("The message needs a subject and a text.")
    return {**action.payload, "subject": subject, "body": body}


def reason_field(action: PlannedAction, label: str = "Reason recorded in the ERP") -> list[EditField]:
    return [EditField("reason", label, "textarea", action.payload.get("reason"))]


def apply_reason_edit(action: PlannedAction, form: dict[str, Any]) -> dict[str, Any]:
    reason = clean(form.get("reason"), 480)
    if not reason:
        raise EditError("Give a reason - it is recorded with the change in the ERP.")
    return {**action.payload, "reason": reason}
