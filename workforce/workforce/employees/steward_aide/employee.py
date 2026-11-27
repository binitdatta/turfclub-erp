"""AI Raceday Steward's Aide - runs the pre-race compliance checks before every raceday and keeps watching until the off.

Work: every WATCH_MINUTES it reads the race cards of the meetings in the next DAYS_AHEAD days and the ERP's own pre-race
checks for every live runner (GET /races/{id}/runner-checks: horse eligibility and vet withdrawals, jockey and trainer
licences, double bookings). A run starts only when the set of runners with problems changes. The model looks into each
problem (registry, licences, the trainer's other horses) and recommends per runner: tell the trainer to fix it, or
scratch the runner.
Policy:
  * a notice to the trainer -> AUTO (at most one per runner per NOTICE_HOURS), unless the trainer has no e-mail address
    while real e-mail is on;
  * a scratch -> always APPROVAL by a steward (RACING_MANAGE); proposed when the AI recommends it, or by policy when a
    problem is still open within SCRATCH_HOURS of the scratch deadline;
  * past the scratch deadline the aide changes nothing: the problem is reported for the stewards on course.
Write: POST /api/v1/races/{raceId}/entries/{entryId}/scratch as service-account-ai-steward-aide (SVC_ENTRY_SCRATCH).
"""
from __future__ import annotations

import hashlib
from datetime import datetime, timedelta
from pathlib import Path
from typing import Any
from zoneinfo import ZoneInfo

from ...platform.api import ApiError
from ..base import APPROVAL, AUTO, SKIP, ActionResult, Employee, ExecContext, Facts, PlannedAction
from ..common import apply_letter_edits, apply_reason_edit, clean, letter_fields, pending_values, reason_field, recent_letters, send_letter
from .tools import TOOLS

CODE = "steward_aide"
LIVE_RACES = ("SCHEDULED", "DECLARED")
LIVE_MEETINGS = ("PLANNED", "OPEN")


def days_ahead(cfg) -> int:
    return cfg.employee_int(CODE, "DAYS_AHEAD", 2)


def scratch_hours(cfg) -> int:
    return cfg.employee_int(CODE, "SCRATCH_HOURS", 3)


def notice_hours(cfg) -> int:
    return cfg.employee_int(CODE, "NOTICE_HOURS", 24)


def club_now(cfg) -> datetime:
    return datetime.now(ZoneInfo(cfg.CLUB_TIMEZONE)).replace(tzinfo=None)


def _dt(value: Any) -> datetime | None:
    try:
        return datetime.fromisoformat(str(value)[:19]) if value else None
    except ValueError:
        return None


# ----------------------------------------------------------------------------- prepare (deterministic, no LLM)

def prepare(ctx) -> Facts:
    today = ctx.today
    meetings = [m for m in ctx.get("RACING", "/meetings", **{"from": today.isoformat(),
                                                               "to": (today + timedelta(days=days_ahead(ctx.cfg))).isoformat()}) or []
                if m.get("status") in LIVE_MEETINGS]
    if not meetings:
        return Facts(True, f"No race meeting in the next {days_ahead(ctx.cfg)} days.", {"meetings": 0}, fingerprint="")
    now = club_now(ctx.cfg)
    waiting = pending_values(ctx.db, CODE, "entryId")
    noticed = recent_letters(ctx.db, CODE, max(1, -(-notice_hours(ctx.cfg) // 24)), ["TRAINER_NOTICE"])
    runners, checked, races = [], 0, 0
    for m in meetings:
        card = ctx.get("RACING", f"/meetings/{m['id']}/race-card") or {}
        for race in card.get("races") or []:
            if race.get("status") not in LIVE_RACES:
                continue
            races += 1
            checks = ctx.get("RACING", f"/races/{race['id']}/runner-checks") or {}
            deadline = _dt(checks.get("scratchDeadline"))
            for r in checks.get("runners") or []:
                checked += 1
                if r.get("ok"):
                    continue
                minutes_left = int((deadline - now).total_seconds() // 60) if deadline else None
                last_notice = noticed.get(f"entry-{r['entryId']}")
                runners.append({
                    "raceId": checks.get("raceId"), "race": checks.get("race"), "meetingId": m["id"], "meetingCode": m.get("meetingCode"),
                    "meetingDate": checks.get("meetingDate"), "scheduledStart": checks.get("scheduledStart"),
                    "scratchDeadline": checks.get("scratchDeadline"), "minutesToScratchDeadline": minutes_left,
                    "deadlinePassed": minutes_left is not None and minutes_left <= 0,
                    "entryId": r["entryId"], "saddlecloth": r.get("saddlecloth"), "horseId": r.get("horseId"), "horse": r.get("horse"),
                    "jockeyPartyId": r.get("jockeyPartyId"), "jockey": r.get("jockey"), "trainerPartyId": r.get("trainerPartyId"),
                    "trainer": r.get("trainer"), "entryStatus": r.get("status"), "versionNo": r.get("versionNo"),
                    "problems": r.get("problems") or [], "waitingForApproval": str(r["entryId"]) in waiting,
                    "noticeSentAt": last_notice.isoformat(timespec="minutes") if last_notice else None})
    fingerprint = hashlib.sha1(";".join(f"{x['entryId']}:{'|'.join(sorted(x['problems']))}"
                                        for x in sorted(runners, key=lambda x: x["entryId"])).encode()).hexdigest() if runners else ""
    work = [x for x in runners if not x["waitingForApproval"]]
    if not work:
        why = (f"{len(runners)} runner(s) have problems but are already waiting for a steward." if runners
               else f"All {checked} runner(s) in {races} race(s) pass the pre-race checks.")
        return Facts(True, why, {"meetings": len(meetings), "races": races, "runnersChecked": checked}, fingerprint)
    for x in work:
        try:
            trainer = ctx.get("CORE", f"/parties/{x['trainerPartyId']}") if x.get("trainerPartyId") else {}
        except ApiError:
            trainer = {}
        x["trainerEmail"] = (trainer or {}).get("email")
    work.sort(key=lambda x: (x["minutesToScratchDeadline"] if x["minutesToScratchDeadline"] is not None else 10 ** 9))
    soon = sum(1 for x in work if not x["deadlinePassed"] and x["minutesToScratchDeadline"] is not None
               and x["minutesToScratchDeadline"] <= scratch_hours(ctx.cfg) * 60)
    headline = (f"{len(work)} runner(s) fail the pre-race checks across {races} race(s)"
                + (f"; {soon} within {scratch_hours(ctx.cfg)} hours of the scratch deadline" if soon else "") + ".")
    return Facts(False, headline, {"asOf": now.isoformat(timespec="minutes"), "meetings": len(meetings), "races": races,
                                   "runnersChecked": checked, "scratchHours": scratch_hours(ctx.cfg), "runners": work}, fingerprint)


# ----------------------------------------------------------------------------- the notice (facts always from code)

FALLBACK = ("The ERP's pre-race checks found the problem(s) below with your runner. Please resolve them with the "
            "registry or the licensing office before the scratch deadline, or contact the Stewards' office.")


def render_notice(x: dict, opening: str) -> str:
    problems = "\n".join(f"  - {p}" for p in x["problems"])
    return (f"Dear {x.get('trainer') or 'Trainer'},\n\n{opening.strip()}\n\n"
            f"Meeting: {x.get('meetingCode')} ({x.get('meetingDate')})\nRace: {x.get('race')}, scheduled {str(x.get('scheduledStart'))[:16]}\n"
            f"Runner: #{x.get('saddlecloth') or '-'} {x.get('horse')}" + (f", ridden by {x['jockey']}" if x.get("jockey") else "")
            + f"\n\nFound by the pre-race checks:\n{problems}\n\nScratch deadline: {str(x.get('scratchDeadline'))[:16]}\n\n"
            "A runner that still fails the checks at the deadline may be scratched by the stewards. Entry fees are not "
            "refunded after a scratching.\n\nStewards' Office\nRollingstone Turf Club")


# ----------------------------------------------------------------------------- plan (deterministic policy)

PROPOSAL_SCHEMA = {
    "type": "object",
    "properties": {
        "summary": {"type": "string", "description": "2-4 sentences for the stewards: which runners have problems and what "
                                                     "you recommend. Plain English, no markdown."},
        "runners": {"type": "array", "description": "One entry per runner on the worklist.",
                    "items": {"type": "object", "properties": {
                        "entry_id": {"type": "integer"},
                        "recommendation": {"type": "string", "enum": ["NOTIFY_TRAINER", "SCRATCH", "MONITOR"],
                                           "description": "NOTIFY_TRAINER: the trainer can still fix it; SCRATCH: it cannot be "
                                                          "fixed in time (e.g. vet withdrawal); MONITOR: already being fixed"},
                        "notice": {"type": "string", "description": "The personal paragraph(s) to the trainer: 1-2 short "
                                   "paragraphs, no greeting or sign-off (the system adds the race, runner, problems and "
                                   "deadline)."},
                        "reason": {"type": "string", "description": "One or two sentences for the steward: what you found."}},
                        "required": ["entry_id", "recommendation", "reason"]}},
    },
    "required": ["summary", "runners"],
}


def plan(ctx, facts: Facts, proposal: dict | None) -> list[PlannedAction]:
    cfg = ctx.cfg
    by_entry, notes = {}, []
    for p in (proposal or {}).get("runners") or []:
        try:
            by_entry[int(p.get("entry_id"))] = p
        except (TypeError, ValueError):
            notes.append(f"Ignored a recommendation with an invalid entry id ({p.get('entry_id')!r}).")
    actions: list[PlannedAction] = []
    for x in facts.data.get("runners") or []:
        eid = x["entryId"]
        p = by_entry.pop(eid, None)
        rec = (p or {}).get("recommendation") or "NOTIFY_TRAINER"
        ai_reason = clean((p or {}).get("reason"), 600)
        label = f"#{x.get('saddlecloth') or '-'} {x['horse']} ({x['race']}, {x['meetingCode']})"
        problems = "; ".join(x["problems"])
        minutes = x.get("minutesToScratchDeadline")
        if x.get("deadlinePassed"):
            actions.append(PlannedAction(f"scratch-{eid}", "SCRATCH_RUNNER", f"Scratch {label} - deadline passed",
                                         f"Problems: {problems}. The scratch deadline has passed - the stewards on course decide.",
                                         {"raceId": x["raceId"], "entryId": eid, "horse": x["horse"], "race": x["race"]}, SKIP,
                                         ["Past the scratch deadline the aide changes nothing; reported for the stewards."]))
            continue
        if rec != "MONITOR" and not x.get("noticeSentAt"):
            opening = clean((p or {}).get("notice"), 2000) or FALLBACK
            reasons = [] if p else ["The AI wrote no notice for this runner, so the standard wording is used."]
            mode = AUTO
            if not x.get("trainerEmail") and cfg.MAIL_MODE == "smtp":
                mode = APPROVAL
                reasons.insert(0, "The trainer has no e-mail address in the party register.")
            actions.append(PlannedAction(
                f"notice-{eid}", "TRAINER_NOTICE", f"Notice to {x.get('trainer') or 'the trainer'}: {label}",
                f"Problems: {problems}.",
                {"entryId": eid, "raceId": x["raceId"], "partyId": x.get("trainerPartyId"), "partyName": x.get("trainer"),
                 "recipient": x.get("trainerEmail"), "horse": x["horse"], "race": x["race"], "problems": x["problems"],
                 "subject": f"Pre-race check: {x['horse']} in {x['race']} ({x['meetingCode']})",
                 "body": render_notice(x, opening), "references": [f"entry-{eid}"]}, mode, reasons))
        elif x.get("noticeSentAt"):
            notes.append(f"{x['horse']}: the trainer was already notified at {x['noticeSentAt']}.")
        near = minutes is not None and minutes <= scratch_hours(cfg) * 60
        if rec == "SCRATCH" or near:
            why = []
            if rec == "SCRATCH":
                why.append(f"The AI recommends scratching: {ai_reason or 'no reason given'}")
            if near:
                why.append(f"Policy: the problem is still open {minutes} minutes before the scratch deadline "
                           f"(threshold {scratch_hours(cfg)} hours).")
            actions.append(PlannedAction(
                f"scratch-{eid}", "SCRATCH_RUNNER", f"Scratch {label}",
                f"Problems: {problems}. Scratch deadline {str(x.get('scratchDeadline'))[:16]}.",
                {"raceId": x["raceId"], "entryId": eid, "versionNo": x.get("versionNo"), "horse": x["horse"], "race": x["race"],
                 "meetingCode": x["meetingCode"], "trainer": x.get("trainer"), "jockey": x.get("jockey"), "problems": x["problems"],
                 "scratchDeadline": x.get("scratchDeadline"),
                 "reason": f"Pre-race checks: {problems}"[:480]},
                APPROVAL, ["Scratchings always need a steward's approval."] + why))
    for eid in by_entry:
        notes.append(f"Ignored a recommendation for entry {eid}: not on this run's worklist.")
    if notes and actions:
        actions[0].reasons.extend(notes)
    return actions


# ----------------------------------------------------------------------------- execute

def execute(ectx: ExecContext, action: PlannedAction) -> ActionResult:
    p = action.payload
    if action.kind == "SCRATCH_RUNNER":
        try:
            r = ectx.api.post("RACING", f"/races/{p['raceId']}/entries/{p['entryId']}/scratch",
                              {"reason": p["reason"], "versionNo": p.get("versionNo")})
        except ApiError as e:
            return ActionResult("FAILED", error=str(e), response=e.body)
        return ActionResult("DONE", erp_reference=f"{p['horse']} {r.get('status')}", response=r)
    return send_letter(ectx, action, "AI Raceday Steward's Aide", "Pre-race notice")


def edit_fields(action: PlannedAction):
    if action.kind == "SCRATCH_RUNNER":
        return reason_field(action, "Reason recorded with the scratching")
    return letter_fields(action, "The race, runner, problems and deadline come from the ERP's pre-race checks.")


def apply_edits(action: PlannedAction, form: dict[str, Any]) -> dict[str, Any]:
    return apply_reason_edit(action, form) if action.kind == "SCRATCH_RUNNER" else apply_letter_edits(action, form)


def settings(cfg) -> list[tuple[str, str]]:
    return [("Looks ahead", f"{days_ahead(cfg)} days of race meetings"),
            ("Trainer notices", f"at most one per runner every {notice_hours(cfg)} hours"),
            ("Scratch proposal", f"recommended by the AI, or any problem still open {scratch_hours(cfg)} hours before the deadline")]


EMPLOYEE = Employee(
    code=CODE,
    name="Nova",
    title="AI Raceday Steward's Aide",
    description="Runs the pre-race compliance checks on every runner before each raceday, tells trainers what to fix, and "
                "asks a steward before any runner is scratched.",
    icon="bi-flag",
    client_id="ai-steward-aide",
    reads=("RACING", "HORSE", "PARTICIPANT", "CORE"),
    writes=("Sends pre-race notices to trainers (recorded in the workforce schema)",
            "Scratches a runner (POST /api/v1/races/{raceId}/entries/{entryId}/scratch)"),
    write_role="SVC_ENTRY_SCRATCH",
    approver_role="RACING_MANAGE",
    approver_label="Steward (RACING_MANAGE)",
    toolbox=TOOLS,
    prompt_file=Path(__file__).with_name("prompt.md"),
    proposal_schema=PROPOSAL_SCHEMA,
    prepare=prepare,
    plan=plan,
    execute=execute,
    edit_fields=edit_fields,
    apply_edits=apply_edits,
    default_cron="0 7 * * *",
    watch_minutes=30,
    escalate_after_minutes=60,
    expire_after_hours=24,
    minutes_saved_per_action=15,
    autonomy=("Sends a notice to the trainer on its own when a runner fails a pre-race check.",
              "Asks a steward before every scratching - proposed when it recommends one or when a problem is still open "
              "close to the scratch deadline.",
              "Changes nothing after the scratch deadline: that is for the stewards on course."),
    view_roles=("RACING_VIEW",),
    settings=settings,
)
