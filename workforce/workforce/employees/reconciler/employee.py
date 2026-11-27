"""AI Treasury Reconciler - keeps the bank reconciliations up to date every weekday and whenever a statement is imported.

Work: reads every OPEN bank reconciliation and its unmatched statement lines, each with the GL lines the ERP itself
offers as candidates (same amount, inside the match window, not used by another reconciliation). A run starts when the
set of unmatched lines changes. The model looks at the candidates (journals, parties, earlier months) and proposes per
line: match it to one GL line, send a bank charge or interest line to the GL, or leave it for treasury.
Policy:
  * a match is only ever to one of the ERP's own candidates; AUTO when it is the only candidate, within AUTO_LIMIT
    (default $5,000) and at most CLOSE_DAYS apart - otherwise APPROVAL by a treasury manager (TREASURY_MANAGE);
  * a bank charge / interest line with no candidate -> sent to the GL: AUTO within CHARGE_LIMIT (default $100),
    otherwise APPROVAL; never twice for the same line;
  * completing the reconciliation stays a person's job on the screen.
Write: POST /api/v1/reconciliations/{id}/matches and POST /api/v1/bank-transactions/{id}/post-to-gl as
service-account-ai-reconciler (SVC_BANK_RECON).
"""
from __future__ import annotations

import hashlib
from pathlib import Path
from typing import Any

from ...platform.api import ApiError
from ..base import APPROVAL, AUTO, SKIP, ActionResult, Employee, ExecContext, Facts, PlannedAction
from ..common import apply_reason_edit, clean, cooling_down, d, done_values, fmt, iso_date, money, pending_values, reason_field
from .tools import TOOLS

CODE = "reconciler"


def auto_limit(cfg):
    return cfg.employee_dec(CODE, "AUTO_LIMIT", "5000")


def charge_limit(cfg):
    return cfg.employee_dec(CODE, "CHARGE_LIMIT", "100")


def close_days(cfg) -> int:
    return cfg.employee_int(CODE, "CLOSE_DAYS", 3)


def max_lines(cfg) -> int:
    return cfg.employee_int(CODE, "MAX_LINES", 25)


def leave_days(cfg) -> int:
    return cfg.employee_int(CODE, "LEAVE_DAYS", 3)


# ----------------------------------------------------------------------------- prepare (deterministic, no LLM)

def prepare(ctx) -> Facts:
    recs = [r for r in ctx.get("TREASURY", "/reconciliations") or [] if r.get("status") == "OPEN"]
    if not recs:
        return Facts(True, "No bank reconciliation is open.", {"openReconciliations": 0}, fingerprint="")
    waiting = pending_values(ctx.db, CODE, "transactionId")
    left = cooling_down(ctx.db, CODE, "transactionId", leave_days(ctx.cfg))
    posted = done_values(ctx.db, CODE, "POST_BANK_CHARGE", "transactionId")
    lines, summaries, total_unmatched = [], [], 0
    for rec in recs:
        wl = ctx.get("TREASURY", f"/reconciliations/{rec['id']}/worklist") or {}
        info = wl.get("reconciliation") or rec
        summaries.append({"reconciliationId": info["id"], "bankAccountId": info.get("bankAccountId"), "bankAccount": info.get("bankAccount"),
                          "statementDate": info.get("statementDate"), "summary": info.get("summary")})
        for t in wl.get("unmatched") or []:
            total_unmatched += 1
            tid = str(t["transactionId"])
            sent = tid in posted
            if tid in waiting or tid in left or (sent and not t.get("candidates")):
                continue
            when = iso_date(t.get("valueDate"))
            cands = [{**c, "amount": money(c.get("amount")),
                      "daysApart": abs((iso_date(c.get("journalDate")) - when).days) if when and iso_date(c.get("journalDate")) else None}
                     for c in t.get("candidates") or []]
            lines.append({"reconciliationId": info["id"], "bankAccountId": info.get("bankAccountId"), "bankAccount": info.get("bankAccount"),
                          "statementDate": info.get("statementDate"), "transactionId": t["transactionId"],
                          "valueDate": t.get("valueDate"), "bankReference": t.get("bankReference"), "description": t.get("description"),
                          "amount": money(t.get("amount")), "glReference": t.get("glReference"), "sentToGlAlready": sent,
                          "candidates": cands})
    fingerprint = hashlib.sha1(";".join(f"{x['transactionId']}:{','.join(str(c['journalLineId']) for c in x['candidates'])}"
                                        for x in sorted(lines, key=lambda x: x["transactionId"])).encode()).hexdigest() if lines else ""
    if not lines:
        return Facts(True, f"{len(recs)} open reconciliation(s), {total_unmatched} unmatched line(s) - none new to work on.",
                     {"openReconciliations": len(recs), "unmatched": total_unmatched, "reconciliations": summaries}, fingerprint)
    lines.sort(key=lambda x: (len(x["candidates"]) != 1, -abs(x["amount"])))
    selected = lines[:max_lines(ctx.cfg)]
    single = sum(1 for x in selected if len(x["candidates"]) == 1)
    none = sum(1 for x in selected if not x["candidates"])
    headline = (f"{len(selected)} unmatched statement line(s) in {len(recs)} open reconciliation(s): {single} with one GL candidate, "
                f"{len(selected) - single - none} with several, {none} with none.")
    return Facts(False, headline, {"asOf": ctx.today.isoformat(), "openReconciliations": len(recs), "unmatched": total_unmatched,
                                   "autoMatchLimit": money(auto_limit(ctx.cfg)), "chargeLimit": money(charge_limit(ctx.cfg)),
                                   "reconciliations": summaries, "notThisRun": max(len(lines) - len(selected), 0),
                                   "lines": selected}, fingerprint)


# ----------------------------------------------------------------------------- plan (deterministic policy)

PROPOSAL_SCHEMA = {
    "type": "object",
    "properties": {
        "summary": {"type": "string", "description": "2-4 sentences for the treasury manager: what you matched, what you sent to "
                                                     "the GL and what is left. Plain English, no markdown."},
        "lines": {"type": "array", "description": "One entry per statement line on the worklist.",
                  "items": {"type": "object", "properties": {
                      "transaction_id": {"type": "integer"},
                      "action": {"type": "string", "enum": ["MATCH", "POST_TO_GL", "LEAVE"],
                                 "description": "MATCH to one candidate GL line; POST_TO_GL for a bank charge or interest with "
                                                "no GL entry; LEAVE for treasury to investigate"},
                      "journal_line_id": {"type": "integer", "description": "For MATCH: the chosen candidate"},
                      "reason": {"type": "string", "description": "One or two sentences for the treasury manager."}},
                      "required": ["transaction_id", "action", "reason"]}},
    },
    "required": ["summary", "lines"],
}


def plan(ctx, facts: Facts, proposal: dict | None) -> list[PlannedAction]:
    cfg = ctx.cfg
    by_tx, notes = {}, []
    for p in (proposal or {}).get("lines") or []:
        try:
            by_tx[int(p.get("transaction_id"))] = p
        except (TypeError, ValueError):
            notes.append(f"Ignored a line with an invalid transaction id ({p.get('transaction_id')!r}).")
    used: set[int] = set()
    actions: list[PlannedAction] = []
    for x in facts.data.get("lines") or []:
        tid = x["transactionId"]
        p = by_tx.pop(tid, None)
        cands = {int(c["journalLineId"]): c for c in x["candidates"]}
        if p is None:
            p = ({"action": "MATCH", "journal_line_id": next(iter(cands)), "reason": "The only GL candidate (no AI proposal)."}
                 if len(cands) == 1 and proposal is None else {"action": "LEAVE", "reason": "Not reviewed by the AI."})
        what = p.get("action") or "LEAVE"
        reason = clean(p.get("reason"), 600)
        label = f"{x['bankReference']} {x['valueDate']} {fmt(x['amount'])}"
        if what == "MATCH":
            try:
                jl = int(p.get("journal_line_id"))
            except (TypeError, ValueError):
                jl = None
            c = cands.get(jl) if jl is not None else None
            if c is None:
                notes.append(f"{x['bankReference']}: the AI chose GL line {p.get('journal_line_id')!r}, which is not one of the "
                             f"ERP's candidates - not matched.")
                what = "LEAVE"
            elif jl in used:
                notes.append(f"{x['bankReference']}: GL line {jl} is already matched to another statement line in this run.")
                what = "LEAVE"
            else:
                used.add(jl)
                why = []
                if proposal is None:
                    why.append("The AI did not produce a proposal, so a treasury manager must approve.")
                if len(cands) > 1:
                    why.append(f"The AI chose one of {len(cands)} GL candidates with the same amount.")
                if d(abs(x["amount"])) > auto_limit(cfg):
                    why.append(f"{fmt(abs(x['amount']))} is above the {fmt(auto_limit(cfg))} auto-match limit.")
                if c.get("daysApart") is not None and c["daysApart"] > close_days(cfg):
                    why.append(f"The GL line is {c['daysApart']} days from the statement line (more than {close_days(cfg)}).")
                actions.append(PlannedAction(
                    f"match-{tid}", "MATCH_BANK_LINE", f"Match {label} to {c['journalNo']}", reason or "Same amount, close date.",
                    {"reconciliationId": x["reconciliationId"], "bankAccount": x["bankAccount"], "transactionId": tid,
                     "bankReference": x["bankReference"], "valueDate": x["valueDate"], "description": x.get("description"),
                     "amount": x["amount"], "journalLineId": jl, "journalNo": c["journalNo"], "journalDate": c.get("journalDate"),
                     "glDescription": c.get("description"), "sourceModule": c.get("sourceModule"),
                     "sourceReference": c.get("sourceReference"), "candidates": len(cands),
                     "reason": f"AI reconciler: {reason or 'same amount, close date'}"[:480]},
                    APPROVAL if why else AUTO, why, abs(x["amount"])))
                continue
        if what == "POST_TO_GL":
            if cands:
                notes.append(f"{x['bankReference']}: the AI proposed sending it to the GL, but the ERP offers {len(cands)} GL "
                             f"candidate(s) - match it instead.")
            elif x.get("sentToGlAlready"):
                notes.append(f"{x['bankReference']}: already sent to the GL - it will be matched once the GL has posted it.")
            else:
                why = []
                if d(abs(x["amount"])) > charge_limit(cfg):
                    why.append(f"{fmt(abs(x['amount']))} is above the {fmt(charge_limit(cfg))} limit for bank charges and interest.")
                kind = "bank charge" if x["amount"] < 0 else "bank interest"
                actions.append(PlannedAction(
                    f"post-{tid}", "POST_BANK_CHARGE", f"Send {kind} {label} to the GL", reason or f"A {kind} with no GL entry.",
                    {"reconciliationId": x["reconciliationId"], "bankAccount": x["bankAccount"], "transactionId": tid,
                     "bankReference": x["bankReference"], "valueDate": x["valueDate"], "description": x.get("description"),
                     "amount": x["amount"], "eventType": "BANK_CHARGE" if x["amount"] < 0 else "BANK_INTEREST",
                     "reason": f"AI reconciler: {reason or kind}"[:480]},
                    APPROVAL if why else AUTO, why, abs(x["amount"])))
                continue
        actions.append(PlannedAction(f"leave-{tid}", "MATCH_BANK_LINE", f"{label} - left for treasury",
                                     reason or "Left for treasury.",
                                     {"transactionId": tid, "bankReference": x["bankReference"], "amount": x["amount"]}, SKIP,
                                     [f"Left for treasury: {reason or 'no reason given'}"], abs(x["amount"])))
    for tid in by_tx:
        notes.append(f"Ignored a line for statement line {tid}: not on this run's worklist.")
    if notes and actions:
        actions[0].reasons.extend(notes)
    return actions


# ----------------------------------------------------------------------------- execute

def execute(ectx: ExecContext, action: PlannedAction) -> ActionResult:
    p = action.payload
    try:
        if action.kind == "POST_BANK_CHARGE":
            r = ectx.api.post("TREASURY", f"/bank-transactions/{p['transactionId']}/post-to-gl", {"reason": p["reason"]})
            return ActionResult("DONE", erp_reference=f"{r.get('eventType')} {r.get('glReference')}", response=r)
        r = ectx.api.post("TREASURY", f"/reconciliations/{p['reconciliationId']}/matches",
                          {"bankTransactionId": p["transactionId"], "journalLineId": p["journalLineId"], "reason": p["reason"]})
    except ApiError as e:
        return ActionResult("FAILED", error=str(e), response=e.body)
    return ActionResult("DONE", erp_reference=f"{r.get('bankReference')} matched to {r.get('journalNo')}", response=r)


def edit_fields(action: PlannedAction):
    return reason_field(action, "Note recorded with the change")


def apply_edits(action: PlannedAction, form: dict[str, Any]) -> dict[str, Any]:
    return apply_reason_edit(action, form)


def settings(cfg) -> list[tuple[str, str]]:
    return [("Auto-match", f"a single GL candidate up to {fmt(auto_limit(cfg))}, at most {close_days(cfg)} days apart"),
            ("Bank charges / interest", f"sent to the GL on its own up to {fmt(charge_limit(cfg))}"),
            ("Lines per run", f"up to {max_lines(cfg)}"),
            ("Left or rejected", f"not proposed again for {leave_days(cfg)} days")]


EMPLOYEE = Employee(
    code=CODE,
    name="Theo",
    title="AI Treasury Reconciler",
    description="Matches bank statement lines to the general ledger in every open bank reconciliation, books bank charges "
                "and interest, and asks a treasury manager before any match that is not clear-cut.",
    icon="bi-bank",
    client_id="ai-reconciler",
    reads=("TREASURY", "GL", "CORE"),
    writes=("Matches statement lines to GL lines (POST /api/v1/reconciliations/{id}/matches)",
            "Sends bank charges and interest to the GL (POST /api/v1/bank-transactions/{id}/post-to-gl)"),
    write_role="SVC_BANK_RECON",
    approver_role="TREASURY_MANAGE",
    approver_label="Treasury manager (TREASURY_MANAGE)",
    toolbox=TOOLS,
    prompt_file=Path(__file__).with_name("prompt.md"),
    proposal_schema=PROPOSAL_SCHEMA,
    prepare=prepare,
    plan=plan,
    execute=execute,
    edit_fields=edit_fields,
    apply_edits=apply_edits,
    default_cron="45 6 * * 1-5",
    watch_minutes=60,
    escalate_after_minutes=480,
    expire_after_hours=72,
    minutes_saved_per_action=5,
    autonomy=("Matches a statement line on its own only to the ERP's single GL candidate, within the auto-match limit and "
              "a few days apart.",
              "Asks a treasury manager when there are several candidates, the amount is large or the dates are far apart.",
              "Sends small bank charges and interest to the GL on its own; never completes a reconciliation."),
    view_roles=("TREASURY_VIEW", "GL_VIEW"),
    settings=settings,
)
