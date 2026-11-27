"""AI Events Coordinator - watches bookings for the club's events every morning and keeps the hospitality team ahead.

Work: reads the upcoming events (GET /events: capacity, places booked and left, price) and the race meetings on the
same days, and picks out:
  * events starting within BRIEF_DAYS that have no briefing yet -> a briefing for the hospitality team (bookings, places
    left, the raceday crowd, reservations in the outlets that day, low stock);
  * events within PROMO_DAYS whose bookings are below LOW_FILL_PCT of capacity -> a promotion to the members' list.
Policy:
  * briefing to the hospitality team -> AUTO (once per event);
  * promotion to members -> always APPROVAL by a hospitality manager (HOSPITALITY_MANAGE), who can edit it; at most one
    per event every REPROMO_DAYS; it is held if it quotes a price that is not the event's price.
Write: none. Service account ai-events holds SVC_READ only. Messages are recorded in the workforce schema and sent
through the mailer to TEAM_EMAIL and MEMBERS_EMAIL.
"""
from __future__ import annotations

from datetime import datetime, timedelta
from pathlib import Path
from typing import Any

from ...platform.api import ApiError
from ..base import APPROVAL, AUTO, SKIP, ActionResult, Employee, ExecContext, Facts, PlannedAction
from ..common import apply_letter_edits, clean, fmt, foreign_amounts, letter_fields, money, pending_values, recent_letters, send_letter
from .tools import TOOLS

CODE = "events"


def brief_days(cfg) -> int:
    return cfg.employee_int(CODE, "BRIEF_DAYS", 3)


def promo_days(cfg) -> int:
    return cfg.employee_int(CODE, "PROMO_DAYS", 14)


def low_fill(cfg) -> int:
    return cfg.employee_int(CODE, "LOW_FILL_PCT", 40)


def repromo_days(cfg) -> int:
    return cfg.employee_int(CODE, "REPROMO_DAYS", 7)


def team_email(cfg) -> str:
    return cfg.employee(CODE, "TEAM_EMAIL", "hospitality@rstc.example")


def members_email(cfg) -> str:
    return cfg.employee(CODE, "MEMBERS_EMAIL", "members@rstc.example")


def _start(e: dict) -> datetime | None:
    try:
        return datetime.fromisoformat(str(e.get("startAt"))[:19])
    except ValueError:
        return None


# ----------------------------------------------------------------------------- prepare (deterministic, no LLM)

def prepare(ctx) -> Facts:
    cfg = ctx.cfg
    events = [e for e in ctx.get("HOSPITALITY", "/events") or [] if e.get("status") in ("PUBLISHED", "SOLD_OUT") and _start(e)]
    if not events:
        return Facts(True, "No published event is coming up.", {"events": 0})
    briefed = recent_letters(ctx.db, CODE, 60, ["EVENT_BRIEF"])
    promoted = recent_letters(ctx.db, CODE, repromo_days(cfg), ["MEMBER_PROMOTION"])
    waiting = pending_values(ctx.db, CODE, "eventId")
    horizon = max(brief_days(cfg), promo_days(cfg))
    try:
        meetings = {str(m.get("meetingDate")): m for m in ctx.get("RACING", "/meetings", **{
            "from": ctx.today.isoformat(), "to": (ctx.today + timedelta(days=horizon)).isoformat()}) or []}
    except ApiError:
        meetings = {}
    briefs, promos = [], []
    reservations: dict[str, list] = {}
    for e in sorted(events, key=lambda x: str(x["startAt"])):
        days = (_start(e).date() - ctx.today).days
        if days < 0 or days > horizon:
            continue
        key = f"event-{e['id']}"
        cap = int(e.get("capacity") or 0)
        booked = int(e.get("booked") or 0)
        row = {"eventId": e["id"], "code": e.get("code"), "title": e.get("title"), "outlet": e.get("outlet"), "startAt": e.get("startAt"),
               "endAt": e.get("endAt"), "daysToGo": days, "capacity": cap, "booked": booked, "placesLeft": int(e.get("placesLeft") or 0),
               "fillPct": round(100 * booked / cap) if cap else None, "price": money(e.get("price")), "status": e.get("status"),
               "raceday": meetings.get(str(_start(e).date()), {}).get("meetingCode")}
        if days <= brief_days(cfg) and key not in briefed:
            day = str(_start(e).date())
            if day not in reservations:
                try:
                    reservations[day] = ctx.get("HOSPITALITY", "/reservations", date=day) or []
                except ApiError:
                    reservations[day] = []
            row = {**row, "reservationsThatDay": len(reservations[day]),
                   "coversThatDay": sum(int(r.get("partySize") or 0) for r in reservations[day])}
            briefs.append(row)
        if (row["fillPct"] is not None and row["fillPct"] < low_fill(cfg) and row["status"] == "PUBLISHED" and days >= 1
                and days <= promo_days(cfg) and key not in promoted and str(e["id"]) not in waiting):
            promos.append(row)
    if not briefs and not promos:
        return Facts(True, f"{len(events)} upcoming event(s): none needs a briefing or a promotion today.", {"events": len(events)})
    headline = (f"{len(briefs)} event briefing(s) due" + (f"; {len(promos)} event(s) below {low_fill(cfg)}% booked could use a "
                                                           f"promotion" if promos else "") + ".")
    return Facts(False, headline, {"asOf": ctx.today.isoformat(), "events": len(events), "lowFillPct": low_fill(cfg),
                                   "briefings": briefs, "promotions": promos})


# ----------------------------------------------------------------------------- the messages (facts always from code)

def render_brief(e: dict, text: str) -> str:
    return (f"Hospitality team,\n\n{text.strip()}\n\nEvent: {e['title']} ({e['code']})\nWhere / when: {e['outlet']}, "
            f"{str(e['startAt'])[:16].replace('T', ' ')} to {str(e['endAt'])[11:16]}\nBookings: {e['booked']} of {e['capacity']}"
            f" ({e['fillPct']}%), {e['placesLeft']} places left\nPrice: {fmt(e['price'])}\n"
            + (f"Raceday: {e['raceday']} the same day\n" if e.get("raceday") else "")
            + f"Outlet reservations that day: {e.get('reservationsThatDay', 0)} ({e.get('coversThatDay', 0)} covers)\n\n"
              "Events Office\nRollingstone Turf Club")


def render_promo(e: dict, text: str) -> str:
    return (f"Dear Members,\n\n{text.strip()}\n\n{e['title']}\n{str(e['startAt'])[:16].replace('T', ' ')}, {e['outlet']}\n"
            f"{fmt(e['price'])} per person - {e['placesLeft']} places left\n\nBook at the Members' Office or reply to this "
            "message.\n\nWe look forward to welcoming you,\nThe Events Office\nRollingstone Turf Club")


FALLBACK_BRIEF = "Here is the briefing for the coming event."
FALLBACK_PROMO = "There are still places at one of our coming club events, and we would be delighted to see you there."


# ----------------------------------------------------------------------------- plan (deterministic policy)

PROPOSAL_SCHEMA = {
    "type": "object",
    "properties": {
        "summary": {"type": "string", "description": "2-4 sentences for the hospitality manager. Plain English, no markdown."},
        "briefings": {"type": "array", "description": "One entry per event in `briefings`.",
                      "items": {"type": "object", "properties": {
                          "event_id": {"type": "integer"},
                          "notes": {"type": "string", "description": "1-3 short paragraphs for the team: what to prepare "
                                    "(staffing, raceday crowd, stock to check). The system adds the event facts."}},
                          "required": ["event_id", "notes"]}},
        "promotions": {"type": "array", "description": "One entry per event in `promotions`.",
                       "items": {"type": "object", "properties": {
                           "event_id": {"type": "integer"},
                           "skip": {"type": "boolean", "description": "true = do not promote now"},
                           "subject": {"type": "string"},
                           "message": {"type": "string", "description": "1-2 inviting paragraphs to members; the system adds "
                                       "the date, place, price and places left."},
                           "reason": {"type": "string", "description": "For the hospitality manager."}},
                           "required": ["event_id"]}},
    },
    "required": ["summary"],
}


def _by_event(items: list | None, notes: list[str]) -> dict[int, dict]:
    out = {}
    for p in items or []:
        try:
            out[int(p.get("event_id"))] = p
        except (TypeError, ValueError):
            notes.append(f"Ignored an entry with an invalid event id ({p.get('event_id')!r}).")
    return out


def plan(ctx, facts: Facts, proposal: dict | None) -> list[PlannedAction]:
    cfg = ctx.cfg
    notes: list[str] = []
    briefs = _by_event((proposal or {}).get("briefings"), notes)
    promos = _by_event((proposal or {}).get("promotions"), notes)
    actions: list[PlannedAction] = []
    for e in facts.data.get("briefings") or []:
        p = briefs.pop(e["eventId"], None) or {}
        actions.append(PlannedAction(
            f"brief-{e['eventId']}", "EVENT_BRIEF", f"Briefing: {e['title']} ({str(e['startAt'])[:10]}, {e['booked']}/{e['capacity']} booked)",
            f"{e['daysToGo']} day(s) to go" + (f", raceday {e['raceday']}" if e.get("raceday") else "") + ".",
            {"eventId": e["eventId"], "partyName": "Hospitality team", "recipient": team_email(cfg),
             "subject": f"Event briefing: {e['title']} on {str(e['startAt'])[:10]}",
             "body": render_brief(e, clean(p.get("notes"), 2500) or FALLBACK_BRIEF), "references": [f"event-{e['eventId']}"],
             "amount": None},
            AUTO, [] if p else ["The AI wrote no notes for this event, so the standard briefing is used."]))
    for e in facts.data.get("promotions") or []:
        p = promos.pop(e["eventId"], None) or {}
        if p.get("skip") or (proposal is not None and not p):
            actions.append(PlannedAction(f"promo-{e['eventId']}", "MEMBER_PROMOTION", f"Promotion: {e['title']} - not proposed",
                                         clean(p.get("reason"), 600) or "The AI did not propose a promotion.",
                                         {"eventId": e["eventId"], "title": e["title"]}, SKIP,
                                         [f"Not promoted: {clean(p.get('reason'), 300) or 'no reason given'}"]))
            continue
        text = clean(p.get("message"), 2000) or FALLBACK_PROMO
        why = [f"Messages to all members always need a hospitality manager's approval. {e['booked']} of {e['capacity']} "
               f"places booked ({e['fillPct']}%), {e['daysToGo']} day(s) to go."]
        foreign = foreign_amounts(text, [e["price"]])
        if foreign:
            why.append(f"The message quotes {', '.join(foreign)}, which is not the event's price.")
        if clean(p.get("reason"), 600):
            why.append(f"The AI's view: {clean(p.get('reason'), 600)}")
        actions.append(PlannedAction(
            f"promo-{e['eventId']}", "MEMBER_PROMOTION", f"Promotion to members: {e['title']} ({e['placesLeft']} places left)",
            f"{e['fillPct']}% booked, {e['daysToGo']} day(s) to go.",
            {"eventId": e["eventId"], "partyName": "Members' mailing list", "recipient": members_email(cfg),
             "subject": clean(p.get("subject"), 200) or f"Places still available: {e['title']}",
             "body": render_promo(e, text), "references": [f"event-{e['eventId']}"], "amount": e["price"],
             "booked": e["booked"], "capacity": e["capacity"]},
            APPROVAL, why, e["price"]))
    for eid in list(briefs) + list(promos):
        notes.append(f"Ignored an entry for event {eid}: not on this run's worklist.")
    if notes and actions:
        actions[0].reasons.extend(notes)
    return actions


def execute(ectx: ExecContext, action: PlannedAction) -> ActionResult:
    return send_letter(ectx, action, "AI Events Coordinator",
                       "Member promotion" if action.kind == "MEMBER_PROMOTION" else "Event briefing")


def edit_fields(action: PlannedAction):
    return letter_fields(action, "The date, place, price and places left come from the ERP.")


def apply_edits(action: PlannedAction, form: dict[str, Any]) -> dict[str, Any]:
    return apply_letter_edits(action, form)


def settings(cfg) -> list[tuple[str, str]]:
    return [("Team briefing", f"{brief_days(cfg)} days before each event, to {team_email(cfg)}"),
            ("Member promotion", f"below {low_fill(cfg)}% booked within {promo_days(cfg)} days, to {members_email(cfg)}"),
            ("Promotion interval", f"at most one per event every {repromo_days(cfg)} days")]


EMPLOYEE = Employee(
    code=CODE,
    name="Felix",
    title="AI Events Coordinator",
    description="Watches bookings for the club's events, briefs the hospitality team before each one, and drafts member "
                "promotions for events that are not filling - which a hospitality manager approves.",
    icon="bi-calendar-event",
    client_id="ai-events",
    reads=("HOSPITALITY", "RACING", "INVENTORY"),
    writes=("Sends event briefings to the hospitality team and promotions to members (recorded in the workforce schema) - "
            "no ERP changes",),
    write_role="",
    approver_role="HOSPITALITY_MANAGE",
    approver_label="Hospitality manager (HOSPITALITY_MANAGE)",
    toolbox=TOOLS,
    prompt_file=Path(__file__).with_name("prompt.md"),
    proposal_schema=PROPOSAL_SCHEMA,
    prepare=prepare,
    plan=plan,
    execute=execute,
    edit_fields=edit_fields,
    apply_edits=apply_edits,
    default_cron="50 7 * * *",
    watch_minutes=None,
    escalate_after_minutes=480,
    expire_after_hours=48,
    minutes_saved_per_action=20,
    autonomy=("Sends the hospitality team a briefing before every event on its own.",
              "Asks a hospitality manager before any message to members.",
              "Changes nothing in the ERP: its service account can only read."),
    view_roles=("HOSPITALITY_VIEW",),
    settings=settings,
)
