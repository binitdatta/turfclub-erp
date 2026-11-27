"""AI Membership Officer - looks after renewals every weekday morning.

Work, two parts:
  1. renewal reminders: ACTIVE members whose membership expires within RENEWAL_DAYS (GET /members/expiring) and who
     were not reminded in the last REMINDER_DAYS - the model writes a personal reminder from the member's history
     (plan, years of membership, dependents); the plan, fee and dates are always rendered by code;
  2. unpaid renewals: renewals INVOICED whose period started at least GRACE_DAYS ago (GET /renewals) while the member is
     still ACTIVE, and whose membership-fee invoice is still open in AR - candidates for suspension.
Policy:
  * renewal reminder -> AUTO, unless the text quotes an amount that is not the member's fee;
  * suspension -> always APPROVAL by a membership manager (MEMBERSHIP_MANAGE), who sees the AI's view and can edit the
    notice; when approved, the membership is suspended and the member receives the notice. Never suspended when AR shows
    the fee invoice as paid.
Write: POST /api/v1/members/{id}/suspend as service-account-ai-membership (SVC_MEMBER_SUSPEND). Reinstating stays a
person's job.
"""
from __future__ import annotations

from datetime import timedelta
from pathlib import Path
from typing import Any

from ...platform.api import ApiError
from ..base import APPROVAL, AUTO, SKIP, ActionResult, EditError, EditField, Employee, ExecContext, Facts, PlannedAction
from ..common import (apply_letter_edits, clean, cooling_down, done_values, fmt, foreign_amounts, iso_date, letter_fields, money,
                      pending_values, recent_letters, send_letter)
from .tools import TOOLS

CODE = "membership"


def renewal_days(cfg) -> int:
    return cfg.employee_int(CODE, "RENEWAL_DAYS", 30)


def reminder_days(cfg) -> int:
    return cfg.employee_int(CODE, "REMINDER_DAYS", 14)


def grace_days(cfg) -> int:
    return cfg.employee_int(CODE, "GRACE_DAYS", 30)


def max_members(cfg) -> int:
    return cfg.employee_int(CODE, "MAX_MEMBERS", 10)


def leave_days(cfg) -> int:
    return cfg.employee_int(CODE, "LEAVE_DAYS", 14)


# ----------------------------------------------------------------------------- prepare (deterministic, no LLM)

def _renewed(detail: dict, expires: Any) -> bool:
    """A PAID or WAIVED renewal that starts at or after the current expiry covers the next year already."""
    exp = iso_date(expires)
    for r in detail.get("renewals") or []:
        start = iso_date(r.get("periodStart"))
        if r.get("status") in ("PAID", "WAIVED") and exp and start and start >= exp - timedelta(days=1):
            return True
    return False


def prepare(ctx) -> Facts:
    cfg = ctx.cfg
    reminded = recent_letters(ctx.db, CODE, reminder_days(cfg), ["RENEWAL_REMINDER"])
    waiting = pending_values(ctx.db, CODE, "memberId")
    left_reminders = cooling_down(ctx.db, CODE, "memberId", leave_days(cfg), "RENEWAL_REMINDER")
    left = cooling_down(ctx.db, CODE, "memberId", leave_days(cfg), "SUSPEND_MEMBERSHIP")
    suspended = done_values(ctx.db, CODE, "SUSPEND_MEMBERSHIP", "memberId")
    expiring = ctx.get("MEMBERSHIP", "/members/expiring", days=renewal_days(cfg)) or []
    reminders, already = [], 0
    for m in expiring:
        if str(m["partyId"]) in reminded or str(m["id"]) in waiting or str(m["id"]) in left_reminders:
            already += 1
            continue
        if len(reminders) >= max_members(cfg):
            break
        detail = ctx.get("MEMBERSHIP", f"/members/{m['id']}") or {}
        if _renewed(detail, m.get("expiresOn")):
            continue
        exp = iso_date(m.get("expiresOn"))
        reminders.append({"memberId": m["id"], "memberNumber": m.get("memberNumber"), "partyId": m["partyId"], "name": m.get("name"),
                          "email": m.get("email"), "plan": m.get("plan"), "planName": m.get("planName"),
                          "annualFee": money(m.get("annualFee")), "currency": m.get("currency"), "joinedOn": m.get("joinedOn"),
                          "expiresOn": m.get("expiresOn"), "daysToExpiry": (exp - ctx.today).days if exp else None,
                          "dependents": len(detail.get("dependents") or []),
                          "renewals": [{k: r.get(k) for k in ("periodStart", "periodEnd", "fee", "status")}
                                       for r in (detail.get("renewals") or [])[:5]]})
    started_by = (ctx.today - timedelta(days=grace_days(cfg))).isoformat()
    unpaid, paid_in_ar = [], []
    for r in ctx.get("MEMBERSHIP", "/renewals", status="INVOICED", to=started_by) or []:
        m = r.get("member") or {}
        if m.get("status") != "ACTIVE" or str(m.get("id")) in waiting or str(m.get("id")) in left or str(m.get("id")) in suspended:
            continue
        if len(unpaid) >= max_members(cfg):
            break
        try:
            balance = ctx.get("AR", f"/customers/{m['partyId']}/balance") or {}
        except ApiError:
            balance = {}
        fee_invoice = next((i for i in balance.get("openInvoices") or [] if i.get("sourceReference") == r.get("reference")), None)
        if fee_invoice is None:
            paid_in_ar.append(f"{m.get('name')} ({r.get('reference')})")
            continue
        due = iso_date(fee_invoice.get("dueDate"))
        unpaid.append({"memberId": m["id"], "memberNumber": m.get("memberNumber"), "partyId": m["partyId"], "name": m.get("name"),
                       "email": m.get("email"), "plan": m.get("plan"), "planName": m.get("planName"), "versionNo": m.get("versionNo"),
                       "renewalId": r["id"], "renewalReference": r.get("reference"), "periodStart": r.get("periodStart"),
                       "periodEnd": r.get("periodEnd"), "fee": money(r.get("fee")), "invoiceNumber": fee_invoice.get("invoiceNumber"),
                       "invoiceBalance": money(fee_invoice.get("balance")), "invoiceDueDate": fee_invoice.get("dueDate"),
                       "daysOverdue": max((ctx.today - due).days, 0) if due else None,
                       "totalOpenWithClub": money(balance.get("totalOpen"))})
    notes = [f"Not suspended - the membership fee is no longer open in AR (the renewal may need marking as paid): "
             f"{', '.join(paid_in_ar)}."] if paid_in_ar else []
    if not reminders and not unpaid:
        return Facts(True, f"No renewal reminder is due ({already} member(s) reminded recently) and no unpaid renewal is past "
                           f"the {grace_days(cfg)}-day grace period.",
                     {"expiring": len(expiring), "remindedRecently": already, "notes": notes})
    headline = (f"{len(reminders)} renewal reminder(s) due" + (f"; {len(unpaid)} member(s) with a renewal unpaid "
                                                               f"{grace_days(cfg)}+ days into the new period" if unpaid else "") + ".")
    return Facts(False, headline, {"asOf": ctx.today.isoformat(), "renewalDays": renewal_days(cfg), "graceDays": grace_days(cfg),
                                   "expiring": len(expiring), "remindedRecently": already, "reminders": reminders,
                                   "unpaidRenewals": unpaid, "notes": notes})


# ----------------------------------------------------------------------------- the letters (facts always from code)

def render_reminder(x: dict, text: str) -> str:
    return (f"Dear {x['name']},\n\n{text.strip()}\n\nYour membership: {x.get('planName') or x.get('plan')} ({x['memberNumber']})\n"
            f"Expires on: {x['expiresOn']}\nAnnual fee for the next year: {fmt(x['annualFee'])} {x.get('currency') or ''}".rstrip()
            + "\n\nYou can renew at the Members' Office or reply to this message and we will send you the renewal invoice.\n\n"
            "With best wishes,\nThe Members' Office\nRollingstone Turf Club")


def render_suspension(x: dict, text: str) -> str:
    return (f"Dear {x['name']},\n\n{text.strip()}\n\nMembership: {x.get('planName') or x.get('plan')} ({x['memberNumber']})\n"
            f"Renewal {x['renewalReference']} for {x['periodStart']} to {x['periodEnd']}: invoice {x['invoiceNumber']}, "
            f"{fmt(x['invoiceBalance'])} unpaid since {x['invoiceDueDate']}\n\n"
            "While your membership is suspended, member access, guest passes and member pricing are paused. It is "
            "reinstated as soon as the renewal is settled - please contact the Members' Office.\n\n"
            "Kind regards,\nThe Members' Office\nRollingstone Turf Club")


FALLBACK_REMINDER = "Your club membership is coming up for renewal, and we would love you to stay with us for another season."
FALLBACK_SUSPENSION = ("Despite our reminders, the renewal of your membership remains unpaid, and your membership has "
                       "therefore been suspended.")


# ----------------------------------------------------------------------------- plan (deterministic policy)

PROPOSAL_SCHEMA = {
    "type": "object",
    "properties": {
        "summary": {"type": "string", "description": "2-4 sentences for the membership manager. Plain English, no markdown."},
        "members": {"type": "array", "description": "One entry per member on the worklist (reminders and unpaid renewals).",
                    "items": {"type": "object", "properties": {
                        "member_id": {"type": "integer"},
                        "skip": {"type": "boolean", "description": "true = do not write to / suspend this member now"},
                        "message": {"type": "string", "description": "The personal paragraph(s): 1-2 short paragraphs, no "
                                    "greeting or sign-off; the system adds the plan, fee, dates and invoice from the ERP."},
                        "recommend_suspension": {"type": "boolean", "description": "Unpaid renewals only: your view"},
                        "reason": {"type": "string", "description": "For the membership manager: what you found."}},
                        "required": ["member_id", "reason"]}},
    },
    "required": ["summary", "members"],
}


def plan(ctx, facts: Facts, proposal: dict | None) -> list[PlannedAction]:
    cfg = ctx.cfg
    by_member, notes = {}, list(facts.data.get("notes") or [])
    for p in (proposal or {}).get("members") or []:
        try:
            by_member[int(p.get("member_id"))] = p
        except (TypeError, ValueError):
            notes.append(f"Ignored an entry with an invalid member id ({p.get('member_id')!r}).")
    actions: list[PlannedAction] = []
    for x in facts.data.get("reminders") or []:
        p = by_member.pop(x["memberId"], None) or {}
        if p.get("skip"):
            actions.append(PlannedAction(f"reminder-{x['memberId']}", "RENEWAL_REMINDER", f"Renewal reminder to {x['name']} - skipped",
                                         clean(p.get("reason"), 600) or "Skipped by the AI.",
                                         {"memberId": x["memberId"], "partyId": x["partyId"], "partyName": x["name"]}, SKIP,
                                         [f"Skipped by the AI: {clean(p.get('reason'), 300) or 'no reason given'}"]))
            continue
        text = clean(p.get("message"), 2000) or FALLBACK_REMINDER
        why = [] if p else ["The AI wrote no reminder for this member, so the standard wording is used."]
        foreign = foreign_amounts(text, [x["annualFee"]])
        if foreign:
            why.insert(0, f"The reminder quotes {', '.join(foreign)}, which is not the member's fee.")
        if not x.get("email") and cfg.MAIL_MODE == "smtp":
            why.insert(0, "The member has no e-mail address in the party register.")
        actions.append(PlannedAction(
            f"reminder-{x['memberId']}", "RENEWAL_REMINDER", f"Renewal reminder to {x['name']} (expires {x['expiresOn']})",
            f"{x.get('planName') or x['plan']}, {fmt(x['annualFee'])}, {x['daysToExpiry']} days to expiry.",
            {"memberId": x["memberId"], "partyId": x["partyId"], "partyName": x["name"], "recipient": x.get("email"),
             "memberNumber": x["memberNumber"], "plan": x.get("planName") or x["plan"], "expiresOn": x["expiresOn"],
             "amount": x["annualFee"], "subject": "Your Rollingstone Turf Club membership is due for renewal",
             "body": render_reminder(x, text), "references": [x["memberNumber"]]},
            APPROVAL if foreign or (not x.get("email") and cfg.MAIL_MODE == "smtp") else AUTO, why, x["annualFee"]))
    for x in facts.data.get("unpaidRenewals") or []:
        p = by_member.pop(x["memberId"], None) or {}
        view = clean(p.get("reason"), 600)
        if p.get("skip"):
            actions.append(PlannedAction(f"suspend-{x['memberId']}", "SUSPEND_MEMBERSHIP", f"Suspend {x['name']} - not proposed",
                                         view or "The AI advises against suspension now.",
                                         {"memberId": x["memberId"], "partyId": x["partyId"], "name": x["name"]}, SKIP,
                                         [f"The AI advises against suspension now: {view or 'no reason given'}"], x["invoiceBalance"]))
            continue
        text = clean(p.get("message"), 2000) or FALLBACK_SUSPENSION
        reasons = [f"Suspensions always need a membership manager's approval. Policy: renewal {x['renewalReference']} "
                   f"({fmt(x['invoiceBalance'])}) is unpaid {x['daysOverdue']} days after its due date, and the new period "
                   f"started on {x['periodStart']}."]
        if view:
            reasons.append(f"The AI's view: {view}" + (" (it recommends against)" if p.get("recommend_suspension") is False else ""))
        actions.append(PlannedAction(
            f"suspend-{x['memberId']}", "SUSPEND_MEMBERSHIP", f"Suspend {x['name']} ({x['memberNumber']}) - renewal unpaid",
            f"Invoice {x['invoiceNumber']} {fmt(x['invoiceBalance'])} unpaid; {fmt(x['totalOpenWithClub'])} open with the club in total.",
            {"memberId": x["memberId"], "versionNo": x.get("versionNo"), "partyId": x["partyId"], "partyName": x["name"],
             "recipient": x.get("email"), "memberNumber": x["memberNumber"], "renewalReference": x["renewalReference"],
             "invoiceNumber": x["invoiceNumber"], "amount": x["invoiceBalance"], "daysOverdue": x["daysOverdue"],
             "reason": f"Renewal {x['renewalReference']} unpaid ({x['invoiceNumber']}, {x['daysOverdue']} days overdue)"[:480],
             "subject": "Your Rollingstone Turf Club membership has been suspended",
             "body": render_suspension(x, text), "references": [x["memberNumber"]]},
            APPROVAL, reasons, x["invoiceBalance"]))
    for mid in by_member:
        notes.append(f"Ignored an entry for member {mid}: not on this run's worklist.")
    if notes and actions:
        actions[0].reasons.extend(notes)
    return actions


# ----------------------------------------------------------------------------- execute

def execute(ectx: ExecContext, action: PlannedAction) -> ActionResult:
    p = action.payload
    if action.kind != "SUSPEND_MEMBERSHIP":
        return send_letter(ectx, action, "AI Membership Officer", "Renewal reminder")
    try:
        member = ectx.api.post("MEMBERSHIP", f"/members/{p['memberId']}/suspend", {"reason": p["reason"], "versionNo": p.get("versionNo")})
    except ApiError as e:
        return ActionResult("FAILED", error=str(e), response=e.body)
    letter = send_letter(ectx, action, "AI Membership Officer", "Suspension notice")
    ref = f"{member.get('memberNumber')} {member.get('status')}"
    if letter.status != "DONE":
        return ActionResult("DONE", erp_reference=ref, response={"member": member, "notice": f"not sent: {letter.error}"})
    return ActionResult("DONE", erp_reference=ref, response={"member": member, "notice": letter.response},
                        document=letter.document)


def edit_fields(action: PlannedAction):
    fields = letter_fields(action, "The plan, fee, dates and invoice come from the ERP.")
    if action.kind == "SUSPEND_MEMBERSHIP":
        fields = [EditField("reason", "Reason recorded with the suspension", "textarea", action.payload.get("reason"))] + fields
    return fields


def apply_edits(action: PlannedAction, form: dict[str, Any]) -> dict[str, Any]:
    payload = apply_letter_edits(action, form)
    if action.kind == "SUSPEND_MEMBERSHIP":
        reason = clean(form.get("reason"), 480)
        if not reason:
            raise EditError("Give a reason for the suspension.")
        payload["reason"] = reason
    return payload


def settings(cfg) -> list[tuple[str, str]]:
    return [("Renewal reminders", f"{renewal_days(cfg)} days before expiry, at most one every {reminder_days(cfg)} days"),
            ("Suspension", f"renewal still unpaid {grace_days(cfg)} days into the new period, and open in AR"),
            ("Members per run", f"up to {max_members(cfg)} reminders and {max_members(cfg)} suspensions")]


EMPLOYEE = Employee(
    code=CODE,
    name="Iris",
    title="AI Membership Officer",
    description="Sends personal renewal reminders to members whose membership is about to expire, and asks a membership "
                "manager before suspending anyone whose renewal is still unpaid.",
    icon="bi-person-vcard",
    client_id="ai-membership",
    reads=("MEMBERSHIP", "AR", "CORE"),
    writes=("Sends renewal reminders and suspension notices (recorded in the workforce schema)",
            "Suspends a membership (POST /api/v1/members/{id}/suspend)"),
    write_role="SVC_MEMBER_SUSPEND",
    approver_role="MEMBERSHIP_MANAGE",
    approver_label="Membership manager (MEMBERSHIP_MANAGE)",
    toolbox=TOOLS,
    prompt_file=Path(__file__).with_name("prompt.md"),
    proposal_schema=PROPOSAL_SCHEMA,
    prepare=prepare,
    plan=plan,
    execute=execute,
    edit_fields=edit_fields,
    apply_edits=apply_edits,
    default_cron="40 8 * * 1-5",
    watch_minutes=None,
    escalate_after_minutes=1440,
    expire_after_hours=120,
    minutes_saved_per_action=10,
    autonomy=("Sends renewal reminders on its own, at most one per member every couple of weeks.",
              "Asks a membership manager before every suspension, and never proposes one when AR shows the fee as paid.",
              "Never reinstates or cancels a membership: that stays with the Members' Office."),
    view_roles=("MEMBERSHIP_VIEW",),
    settings=settings,
)
