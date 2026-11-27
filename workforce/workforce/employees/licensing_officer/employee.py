"""AI Licensing Officer - keeps jockeys', trainers' and owners' licences from lapsing; every weekday morning.

Work: reads every ACTIVE licence (GET /licences) whose validity ends within WINDOW_DAYS (or has already ended) and that
no newer licence of the same person and type replaces, and cross-checks the race cards of the next ENGAGEMENT_DAYS: a
jockey or trainer named on a runner on a race day after their licence ends cannot take part. The model writes a
personal renewal reminder from the person's record (licences, contracts, horses in training).
Policy:
  * a renewal reminder -> AUTO, at most one per licence every REMINDER_DAYS;
  * a licence that ends before a race day the person is already engaged for -> an URGENT notice, APPROVAL by the
    registrar (PARTICIPANT_MANAGE), because it tells them they cannot ride or saddle that runner.
Write: none. Service account ai-licensing holds SVC_READ only; licences are renewed by the registrar in the ERP. The
letters are recorded in the workforce schema and sent through the mailer.
"""
from __future__ import annotations

from datetime import timedelta
from pathlib import Path
from typing import Any

from ...platform.api import ApiError
from ..base import APPROVAL, AUTO, SKIP, ActionResult, Employee, ExecContext, Facts, PlannedAction
from ..common import apply_letter_edits, clean, iso_date, letter_fields, pending_values, recent_letters, send_letter
from .tools import TOOLS

CODE = "licensing"
ROLE = {"JOCKEY": "jockey", "TRAINER": "trainer"}


def window_days(cfg) -> int:
    return cfg.employee_int(CODE, "WINDOW_DAYS", 45)


def engagement_days(cfg) -> int:
    return cfg.employee_int(CODE, "ENGAGEMENT_DAYS", 21)


def reminder_days(cfg) -> int:
    return cfg.employee_int(CODE, "REMINDER_DAYS", 14)


def max_people(cfg) -> int:
    return cfg.employee_int(CODE, "MAX_PEOPLE", 12)


# ----------------------------------------------------------------------------- prepare (deterministic, no LLM)

def engagements(ctx) -> dict[tuple[int, str], list[dict]]:
    """(party id, JOCKEY / TRAINER) -> the runners they are named on in the meetings ahead."""
    out: dict[tuple[int, str], list[dict]] = {}
    to = (ctx.today + timedelta(days=engagement_days(ctx.cfg))).isoformat()
    for m in ctx.get("RACING", "/meetings", **{"from": ctx.today.isoformat(), "to": to}) or []:
        if m.get("status") not in ("PLANNED", "OPEN"):
            continue
        card = ctx.get("RACING", f"/meetings/{m['id']}/race-card") or {}
        for race in card.get("races") or []:
            if race.get("status") not in ("SCHEDULED", "DECLARED"):
                continue
            for r in race.get("runners") or []:
                if r.get("status") not in ("ENTERED", "DECLARED"):
                    continue
                for kind, key in (("JOCKEY", "jockeyPartyId"), ("TRAINER", "trainerPartyId")):
                    if r.get(key):
                        out.setdefault((int(r[key]), kind), []).append(
                            {"meetingId": m["id"], "meetingCode": m.get("meetingCode"), "meetingDate": m.get("meetingDate"),
                             "race": f"R{race.get('raceNo')} {race.get('raceName')}", "horse": r.get("horse"),
                             "entryId": r.get("entryId")})
    return out


def prepare(ctx) -> Facts:
    cfg = ctx.cfg
    licences = ctx.get("PARTICIPANT", "/licences", status="ACTIVE", size=1000) or []
    horizon = ctx.today + timedelta(days=window_days(cfg))
    latest: dict[tuple[int, str], Any] = {}
    for lic in licences:
        k = (int(lic["partyId"]), lic.get("licenseType"))
        end = iso_date(lic.get("validTo"))
        if end and (k not in latest or end > latest[k]):
            latest[k] = end
    reminded = recent_letters(ctx.db, CODE, reminder_days(cfg))
    waiting = pending_values(ctx.db, CODE, "licenceId")
    expiring = []
    for lic in licences:
        end = iso_date(lic.get("validTo"))
        k = (int(lic["partyId"]), lic.get("licenseType"))
        if not end or end > horizon or latest.get(k, end) > end:
            continue
        if f"licence-{lic['id']}" in reminded or str(lic["id"]) in waiting:
            continue
        expiring.append(lic)
    if not expiring:
        return Facts(True, f"No active licence ends in the next {window_days(cfg)} days without a renewal or a recent reminder.",
                     {"activeLicences": len(licences)})
    engaged = engagements(ctx)
    rows = []
    for lic in sorted(expiring, key=lambda x: str(x.get("validTo"))):
        end = iso_date(lic["validTo"])
        k = (int(lic["partyId"]), lic.get("licenseType"))
        conflicts = [e for e in engaged.get(k, []) if iso_date(e["meetingDate"]) and iso_date(e["meetingDate"]) > end]
        try:
            party = ctx.get("CORE", f"/parties/{lic['partyId']}") or {}
        except ApiError:
            party = {}
        rows.append({"licenceId": lic["id"], "partyId": lic["partyId"], "holder": lic.get("holder"), "email": party.get("email"),
                     "licenceType": lic.get("licenseType"), "licenceNo": lic.get("licenseNo"),
                     "issuingAuthority": lic.get("issuingAuthority"), "validFrom": lic.get("validFrom"), "validTo": lic.get("validTo"),
                     "daysLeft": (end - ctx.today).days, "lapsed": end < ctx.today,
                     "engagementsAfterExpiry": conflicts, "engagementsAhead": len(engaged.get(k, []))})
    rows.sort(key=lambda r: (not r["engagementsAfterExpiry"], r["daysLeft"]))
    selected = rows[:max_people(cfg)]
    urgent = sum(1 for r in selected if r["engagementsAfterExpiry"])
    headline = (f"{len(selected)} licence(s) end within {window_days(cfg)} days"
                + (f"; {urgent} holder(s) are engaged for a race day after their licence ends" if urgent else "") + ".")
    return Facts(False, headline, {"asOf": ctx.today.isoformat(), "activeLicences": len(licences), "windowDays": window_days(cfg),
                                   "notThisRun": max(len(rows) - len(selected), 0), "licences": selected})


# ----------------------------------------------------------------------------- the letter (facts always from code)

def render(r: dict, text: str) -> str:
    out = (f"Dear {r['holder']},\n\n{text.strip()}\n\nLicence: {r['licenceType'].title()} licence {r['licenceNo']}"
           + (f" ({r['issuingAuthority']})" if r.get("issuingAuthority") else "") + f"\nValid until: {r['validTo']}\n")
    if r["engagementsAfterExpiry"]:
        out += "\nYou are currently named for these runners after that date:\n" + "\n".join(
            f"  - {e['meetingDate']} {e['meetingCode']} {e['race']}: {e['horse']}" for e in r["engagementsAfterExpiry"])
        out += ("\n\nWithout a valid licence on race day the entry cannot go ahead with you named. Please renew now, or "
                "agree a replacement with the trainer and the Stewards' office.\n")
    return out + "\nYou can renew at the Licensing Office; bring your current licence and any medical certificate required.\n\n" \
                 "Kind regards,\nThe Licensing Office\nRollingstone Turf Club"


FALLBACK = "Your licence is due to expire soon. Please renew it in good time so that you can continue to take part in racing."


# ----------------------------------------------------------------------------- plan (deterministic policy)

PROPOSAL_SCHEMA = {
    "type": "object",
    "properties": {
        "summary": {"type": "string", "description": "2-4 sentences for the registrar. Plain English, no markdown."},
        "licences": {"type": "array", "description": "One entry per licence on the worklist.",
                     "items": {"type": "object", "properties": {
                         "licence_id": {"type": "integer"},
                         "skip": {"type": "boolean", "description": "true = do not write now (e.g. retired, renewal in hand)"},
                         "message": {"type": "string", "description": "The personal paragraph(s): 1-2 short paragraphs, no "
                                     "greeting or sign-off; the system adds the licence, dates and engagements."},
                         "reason": {"type": "string", "description": "For the registrar: what you found."}},
                         "required": ["licence_id", "reason"]}},
    },
    "required": ["summary", "licences"],
}


def plan(ctx, facts: Facts, proposal: dict | None) -> list[PlannedAction]:
    cfg = ctx.cfg
    by_id, notes = {}, []
    for p in (proposal or {}).get("licences") or []:
        try:
            by_id[int(p.get("licence_id"))] = p
        except (TypeError, ValueError):
            notes.append(f"Ignored an entry with an invalid licence id ({p.get('licence_id')!r}).")
    actions: list[PlannedAction] = []
    for r in facts.data.get("licences") or []:
        p = by_id.pop(r["licenceId"], None) or {}
        label = f"{r['holder']} - {r['licenceType'].lower()} licence {r['licenceNo']} (ends {r['validTo']})"
        urgent = bool(r["engagementsAfterExpiry"])
        kind = "LICENCE_URGENT" if urgent else "LICENCE_REMINDER"
        if p.get("skip"):
            actions.append(PlannedAction(f"licence-{r['licenceId']}", kind, f"{label} - skipped", clean(p.get("reason"), 600) or "Skipped.",
                                         {"licenceId": r["licenceId"], "partyId": r["partyId"], "partyName": r["holder"]}, SKIP,
                                         [f"Skipped by the AI: {clean(p.get('reason'), 300) or 'no reason given'}"]))
            continue
        why = [] if p else ["The AI wrote no message for this licence, so the standard wording is used."]
        if urgent:
            why.insert(0, f"{r['holder']} is named for {len(r['engagementsAfterExpiry'])} runner(s) after the licence ends - "
                          f"urgent notices need the registrar's approval.")
        if not r.get("email") and cfg.MAIL_MODE == "smtp":
            why.insert(0, "The holder has no e-mail address in the party register.")
        needs_person = urgent or (not r.get("email") and cfg.MAIL_MODE == "smtp")
        subject = ("Urgent: your licence ends before your next race day" if urgent
                   else f"Your {r['licenceType'].lower()} licence is due for renewal")
        actions.append(PlannedAction(
            f"licence-{r['licenceId']}", kind, ("Urgent notice: " if urgent else "Renewal reminder: ") + label,
            f"{'Lapsed' if r['lapsed'] else str(r['daysLeft']) + ' days left'}; {r['engagementsAhead']} engagement(s) in the next "
            f"{engagement_days(cfg)} days.",
            {"licenceId": r["licenceId"], "partyId": r["partyId"], "partyName": r["holder"], "recipient": r.get("email"),
             "licenceType": r["licenceType"], "licenceNo": r["licenceNo"], "validTo": r["validTo"],
             "engagements": r["engagementsAfterExpiry"], "subject": subject + " - Rollingstone Turf Club",
             "body": render(r, clean(p.get("message"), 2000) or FALLBACK), "references": [f"licence-{r['licenceId']}"]},
            APPROVAL if needs_person else AUTO, why))
    for lid in by_id:
        notes.append(f"Ignored an entry for licence {lid}: not on this run's worklist.")
    if notes and actions:
        actions[0].reasons.extend(notes)
    return actions


def execute(ectx: ExecContext, action: PlannedAction) -> ActionResult:
    label = "Urgent licence notice" if action.kind == "LICENCE_URGENT" else "Licence reminder"
    return send_letter(ectx, action, "AI Licensing Officer", label)


def edit_fields(action: PlannedAction):
    return letter_fields(action, "The licence, dates and engagements come from the ERP.")


def apply_edits(action: PlannedAction, form: dict[str, Any]) -> dict[str, Any]:
    return apply_letter_edits(action, form)


def settings(cfg) -> list[tuple[str, str]]:
    return [("Reminder window", f"{window_days(cfg)} days before a licence ends"),
            ("Engagements checked", f"race cards of the next {engagement_days(cfg)} days"),
            ("Reminder interval", f"at most one per licence every {reminder_days(cfg)} days")]


EMPLOYEE = Employee(
    code=CODE,
    name="Lena",
    title="AI Licensing Officer",
    description="Reminds jockeys, trainers and owners before their licences run out, checks the race cards for anyone "
                "engaged after their licence ends, and asks the registrar before sending those urgent notices.",
    icon="bi-person-badge",
    client_id="ai-licensing",
    reads=("PARTICIPANT", "RACING", "CORE"),
    writes=("Sends licence renewal reminders and urgent notices (recorded in the workforce schema) - no ERP changes",),
    write_role="",
    approver_role="PARTICIPANT_MANAGE",
    approver_label="Registrar (PARTICIPANT_MANAGE)",
    toolbox=TOOLS,
    prompt_file=Path(__file__).with_name("prompt.md"),
    proposal_schema=PROPOSAL_SCHEMA,
    prepare=prepare,
    plan=plan,
    execute=execute,
    edit_fields=edit_fields,
    apply_edits=apply_edits,
    default_cron="20 8 * * 1-5",
    watch_minutes=None,
    escalate_after_minutes=480,
    expire_after_hours=72,
    minutes_saved_per_action=8,
    autonomy=("Sends licence renewal reminders on its own, at most one per licence every couple of weeks.",
              "Asks the registrar before an urgent notice to someone engaged for a race day after their licence ends.",
              "Changes nothing in the ERP: its service account can only read."),
    view_roles=("PARTICIPANT_VIEW", "RACING_MANAGE", "RACING_VIEW"),
    settings=settings,
)
