"""AI Accounts Payable Clerk - reviews every DRAFT supplier invoice each weekday morning and early afternoon.

Work: reads the DRAFT invoices and, for each, the ERP's own three-way match (GET /invoices/{id}/match: lines total
against the gross, every PO line against what was received and not invoiced elsewhere, with the tolerance) and the
supplier's other invoices (possible duplicates: same invoice number, or same amount within DUPLICATE_DAYS). The model
looks at the purchase order and the supplier's history and decides per invoice: approve it for payment, write to the
supplier about a problem, or leave it for a person.
Policy:
  * APPROVE only when the ERP's match is clean; AUTO when the gross is within AUTO_LIMIT (default $2,500), every line is
    on the purchase order and there is no possible duplicate - otherwise APPROVAL by an AP manager (AP_MANAGE);
  * a query to the supplier -> AUTO (at most one per invoice every QUERY_DAYS), unless it quotes an amount that is not
    on the invoice;
  * the ERP itself still enforces every rule on APPROVE (match, tolerance, a different user from the one who entered it).
Write: POST /api/v1/invoices/{id}/status (APPROVE) as service-account-ai-ap-clerk (SVC_AP_INVOICE_STATUS). It never posts
or pays: an AP user still posts the invoice to the GL and pays it.
"""
from __future__ import annotations

import re
from pathlib import Path
from typing import Any

from ...platform.api import ApiError
from ..base import APPROVAL, AUTO, SKIP, ActionResult, Employee, ExecContext, Facts, PlannedAction
from ..common import (apply_letter_edits, apply_reason_edit, clean, cooling_down, d, fmt, foreign_amounts, iso_date, letter_fields, money,
                      pending_values, reason_field, recent_letters, send_letter)
from .tools import TOOLS

CODE = "ap_clerk"


def auto_limit(cfg):
    return cfg.employee_dec(CODE, "AUTO_LIMIT", "2500")


def max_invoices(cfg) -> int:
    return cfg.employee_int(CODE, "MAX_INVOICES", 10)


def query_days(cfg) -> int:
    return cfg.employee_int(CODE, "QUERY_DAYS", 7)


def duplicate_days(cfg) -> int:
    return cfg.employee_int(CODE, "DUPLICATE_DAYS", 45)


def leave_days(cfg) -> int:
    return cfg.employee_int(CODE, "LEAVE_DAYS", 2)


def auto_approve(cfg) -> bool:
    return cfg.employee_bool(CODE, "AUTO_APPROVE", True)


def _norm(number: Any) -> str:
    return re.sub(r"[^A-Z0-9]", "", str(number or "").upper()).lstrip("0")


# ----------------------------------------------------------------------------- prepare (deterministic, no LLM)

def duplicates(inv: dict, others: list[dict], days: int) -> list[dict]:
    out = []
    when = iso_date(inv.get("invoiceDate"))
    for o in others:
        if o["id"] == inv["id"] or o.get("status") == "VOID":
            continue
        same_no = _norm(o.get("invoiceNumber")) == _norm(inv.get("invoiceNumber"))
        other_when = iso_date(o.get("invoiceDate"))
        same_amount = (money(o.get("grossAmount")) == money(inv.get("grossAmount")) and when and other_when
                       and abs((when - other_when).days) <= days)
        if same_no or same_amount:
            out.append({"invoiceId": o["id"], "invoiceNumber": o.get("invoiceNumber"), "invoiceDate": o.get("invoiceDate"),
                        "grossAmount": money(o.get("grossAmount")), "status": o.get("status"),
                        "why": "same invoice number" if same_no else f"same amount within {days} days"})
    return out


def prepare(ctx) -> Facts:
    drafts = ctx.get("AP", "/invoices", status="DRAFT") or []
    if not drafts:
        return Facts(True, "No supplier invoice is waiting in DRAFT.", {"drafts": 0})
    waiting = pending_values(ctx.db, CODE, "invoiceId")
    queried = recent_letters(ctx.db, CODE, query_days(ctx.cfg), ["SUPPLIER_QUERY"])
    left = cooling_down(ctx.db, CODE, "invoiceId", leave_days(ctx.cfg))
    todo, skipped_waiting, skipped_queried = [], 0, 0
    for inv in drafts:
        if str(inv["id"]) in waiting:
            skipped_waiting += 1
        elif f"invoice-{inv['id']}" in queried or str(inv["id"]) in left:
            skipped_queried += 1
        else:
            todo.append(inv)
    if not todo:
        return Facts(True, f"{len(drafts)} DRAFT invoice(s), all waiting for an AP manager, queried with the supplier "
                           f"or reviewed recently.",
                     {"drafts": len(drafts), "waitingForApproval": skipped_waiting, "reviewedRecently": skipped_queried})
    todo.sort(key=lambda i: (str(i.get("dueDate") or "9999"), i["id"]))
    selected = todo[:max_invoices(ctx.cfg)]
    by_supplier: dict[int, list[dict]] = {}
    rows = []
    for inv in selected:
        m = ctx.get("AP", f"/invoices/{inv['id']}/match") or {}
        sid = int(m.get("supplierId") or inv.get("supplierId"))
        if sid not in by_supplier:
            by_supplier[sid] = ctx.get("AP", "/invoices", supplierId=sid) or []
        due = iso_date(m.get("dueDate"))
        rows.append({"invoiceId": inv["id"], "reference": m.get("reference"), "invoiceNumber": m.get("invoiceNumber"),
                     "supplierId": sid, "supplierCode": m.get("supplierCode"), "supplier": m.get("supplierName"),
                     "supplierPartyId": m.get("supplierPartyId"), "supplierEmail": m.get("supplierEmail"),
                     "poNumber": m.get("poNumber"), "invoiceDate": m.get("invoiceDate"), "dueDate": m.get("dueDate"),
                     "daysToDue": (due - ctx.today).days if due else None, "currency": m.get("currency"),
                     "grossAmount": money(m.get("grossAmount")), "linesTotal": money(m.get("linesTotal")),
                     "lineCount": m.get("lineCount"), "linesWithoutPo": m.get("linesWithoutPo"), "versionNo": m.get("versionNo"),
                     "enteredBy": m.get("createdBy"), "matchOk": bool(m.get("ok")), "problems": m.get("problems") or [],
                     "match": [{"poLine": r.get("label"), "description": r.get("description"), "received": money(r.get("receivedValue")),
                                "invoicedElsewhere": money(r.get("invoicedElsewhere")), "open": money(r.get("open")),
                                "thisInvoice": money(r.get("thisInvoice")), "limit": money(r.get("limit")), "ok": r.get("ok")}
                               for r in m.get("rows") or []],
                     "possibleDuplicates": duplicates({**inv, **{"invoiceNumber": m.get("invoiceNumber"),
                                                                 "grossAmount": m.get("grossAmount"),
                                                                 "invoiceDate": m.get("invoiceDate")}},
                                                      by_supplier[sid], duplicate_days(ctx.cfg))})
    clean_count = sum(1 for r in rows if r["matchOk"] and not r["possibleDuplicates"])
    value = sum(d(r["grossAmount"]) for r in rows)
    headline = (f"{len(rows)} DRAFT supplier invoice(s) to review ({fmt(value)}); {clean_count} match cleanly"
                + (f", {len(rows) - clean_count} have a problem" if clean_count < len(rows) else "") + ".")
    return Facts(False, headline, {"asOf": ctx.today.isoformat(), "drafts": len(drafts), "autoApprovalLimit": money(auto_limit(ctx.cfg)),
                                   "waitingForApproval": skipped_waiting, "reviewedRecently": skipped_queried,
                                   "notThisRun": max(len(todo) - len(selected), 0), "invoices": rows})


# ----------------------------------------------------------------------------- plan (deterministic policy)

PROPOSAL_SCHEMA = {
    "type": "object",
    "properties": {
        "summary": {"type": "string", "description": "2-4 sentences for the AP manager: what you reviewed, what you approve "
                                                     "and what needs attention. Plain English, no markdown."},
        "invoices": {"type": "array", "description": "One entry per invoice on the worklist.",
                     "items": {"type": "object", "properties": {
                         "invoice_id": {"type": "integer"},
                         "decision": {"type": "string", "enum": ["APPROVE", "QUERY_SUPPLIER", "LEAVE"],
                                      "description": "APPROVE for payment; QUERY_SUPPLIER: write to the supplier about a "
                                                     "problem; LEAVE: a person must look at it"},
                         "reason": {"type": "string", "description": "One or two sentences for the AP manager."},
                         "query": {"type": "string", "description": "For QUERY_SUPPLIER: the paragraph(s) to the supplier - "
                                   "what is wrong and what you need from them. No greeting or sign-off."}},
                         "required": ["invoice_id", "decision", "reason"]}},
    },
    "required": ["summary", "invoices"],
}


def render_query(r: dict, text: str) -> str:
    return (f"Dear {r['supplier']},\n\n{text.strip()}\n\nYour invoice: {r['invoiceNumber']} dated {r['invoiceDate']}, "
            f"{fmt(r['grossAmount'])} {r.get('currency') or ''}".rstrip() + (f", purchase order {r['poNumber']}" if r.get("poNumber") else "")
            + f".\nOur reference: {r['reference']}.\n\nPlease reply to this message or send a corrected invoice or credit "
            "note. We will process the invoice as soon as the query is resolved.\n\nKind regards,\nAccounts Payable\n"
            "Rollingstone Turf Club")


def plan(ctx, facts: Facts, proposal: dict | None) -> list[PlannedAction]:
    cfg = ctx.cfg
    by_id, notes = {}, []
    for p in (proposal or {}).get("invoices") or []:
        try:
            by_id[int(p.get("invoice_id"))] = p
        except (TypeError, ValueError):
            notes.append(f"Ignored a decision with an invalid invoice id ({p.get('invoice_id')!r}).")
    actions: list[PlannedAction] = []
    limit = auto_limit(cfg)
    for r in facts.data.get("invoices") or []:
        iid = r["invoiceId"]
        p = by_id.pop(iid, None)
        label = f"{r['invoiceNumber']} from {r['supplier']} ({fmt(r['grossAmount'])})"
        reason = clean((p or {}).get("reason"), 600)
        decision = (p or {}).get("decision")
        if p is None:
            decision = "APPROVE" if r["matchOk"] and proposal is None else "LEAVE"
        if decision == "APPROVE" and not r["matchOk"]:
            notes.append(f"{r['invoiceNumber']}: the AI proposed approval, but the ERP's match fails "
                         f"({'; '.join(r['problems'])}) - not approved.")
            decision = "LEAVE"
        if decision == "APPROVE":
            why = []
            if proposal is None:
                why.append("The AI did not produce a proposal, so an AP manager must approve.")
            if not auto_approve(cfg):
                why.append("Automatic approval is switched off (AP_CLERK_AUTO_APPROVE=false).")
            if d(r["grossAmount"]) > limit:
                why.append(f"The gross {fmt(r['grossAmount'])} is above the {fmt(limit)} auto-approval limit.")
            if not r.get("poNumber") or (r.get("linesWithoutPo") or 0) > 0:
                why.append(f"{r.get('linesWithoutPo') or r.get('lineCount')} line(s) are not on a purchase order.")
            if r["possibleDuplicates"]:
                why.append("Possible duplicate of " + ", ".join(f"{x['invoiceNumber']} ({x['why']}, {x['status']})"
                                                                for x in r["possibleDuplicates"]) + ".")
            actions.append(PlannedAction(
                f"approve-{iid}", "APPROVE_INVOICE", f"Approve {label}",
                reason or "The three-way match is clean.",
                {"invoiceId": iid, "invoiceNumber": r["invoiceNumber"], "reference": r["reference"], "supplier": r["supplier"],
                 "poNumber": r.get("poNumber"), "grossAmount": r["grossAmount"], "dueDate": r.get("dueDate"),
                 "versionNo": r.get("versionNo"), "match": r["match"], "possibleDuplicates": r["possibleDuplicates"],
                 "reason": f"AI AP clerk: three-way match clean. {reason}"[:480]},
                APPROVAL if why else AUTO, why, r["grossAmount"]))
        elif decision == "QUERY_SUPPLIER":
            text = clean((p or {}).get("query"), 2500)
            if not text:
                notes.append(f"{r['invoiceNumber']}: the AI chose to query the supplier but wrote no text - left for a person.")
                continue
            allowed = [r["grossAmount"], r["linesTotal"]] + [x[k] for x in r["match"] for k in ("received", "open", "thisInvoice", "limit")]
            foreign = foreign_amounts(text, allowed)
            why = []
            if foreign:
                why.append(f"The query quotes {', '.join(foreign)}, which is not on the invoice or its match.")
            if not r.get("supplierEmail") and cfg.MAIL_MODE == "smtp":
                why.append("The supplier has no e-mail address in the party register.")
            actions.append(PlannedAction(
                f"query-{iid}", "SUPPLIER_QUERY", f"Query to {r['supplier']} about {r['invoiceNumber']}", reason or "Invoice query.",
                {"invoiceId": iid, "invoiceNumber": r["invoiceNumber"], "partyId": r.get("supplierPartyId"), "partyName": r["supplier"],
                 "recipient": r.get("supplierEmail"), "subject": f"Query on your invoice {r['invoiceNumber']} - Rollingstone Turf Club",
                 "body": render_query(r, text), "amount": r["grossAmount"], "references": [f"invoice-{iid}"],
                 "problems": r["problems"]},
                APPROVAL if why else AUTO, why, r["grossAmount"]))
        else:
            actions.append(PlannedAction(
                f"leave-{iid}", "APPROVE_INVOICE", f"{label} - left for AP",
                reason or ("; ".join(r["problems"]) or "Left for a person."),
                {"invoiceId": iid, "invoiceNumber": r["invoiceNumber"], "supplier": r["supplier"], "problems": r["problems"]}, SKIP,
                [f"Not approved: {reason or '; '.join(r['problems']) or 'the AI left it for a person'}"], r["grossAmount"]))
    for iid in by_id:
        notes.append(f"Ignored a decision for invoice {iid}: not on this run's worklist.")
    if notes and actions:
        actions[0].reasons.extend(notes)
    return actions


# ----------------------------------------------------------------------------- execute

def execute(ectx: ExecContext, action: PlannedAction) -> ActionResult:
    p = action.payload
    if action.kind == "APPROVE_INVOICE":
        try:
            r = ectx.api.post("AP", f"/invoices/{p['invoiceId']}/status",
                              {"action": "APPROVE", "reason": p["reason"], "versionNo": p.get("versionNo")})
        except ApiError as e:
            return ActionResult("FAILED", error=str(e), response=e.body)
        return ActionResult("DONE", erp_reference=f"{r.get('reference') or p['invoiceNumber']} {r.get('status')}", response=r)
    return send_letter(ectx, action, "AI Accounts Payable Clerk", "Invoice query")


def edit_fields(action: PlannedAction):
    if action.kind == "APPROVE_INVOICE":
        return reason_field(action, "Note recorded with the approval")
    return letter_fields(action, "The invoice number, date and amount come from the ERP.")


def apply_edits(action: PlannedAction, form: dict[str, Any]) -> dict[str, Any]:
    return apply_reason_edit(action, form) if action.kind == "APPROVE_INVOICE" else apply_letter_edits(action, form)


def settings(cfg) -> list[tuple[str, str]]:
    return [("Auto-approval limit", fmt(auto_limit(cfg)) if auto_approve(cfg) else "off - every approval goes to AP"),
            ("Invoices per run", f"up to {max_invoices(cfg)}"),
            ("Supplier queries", f"at most one per invoice every {query_days(cfg)} days"),
            ("Left or rejected", f"not reviewed again for {leave_days(cfg)} days"),
            ("Duplicate check", f"same number, or same amount within {duplicate_days(cfg)} days")]


EMPLOYEE = Employee(
    code=CODE,
    name="Ava",
    title="AI Accounts Payable Clerk",
    description="Reviews every draft supplier invoice against the purchase order and the goods received, approves the "
                "clean ones, queries suppliers about the rest, and asks an AP manager before anything unusual.",
    icon="bi-receipt",
    client_id="ai-ap-clerk",
    reads=("AP", "PROCUREMENT", "CORE"),
    writes=("Approves supplier invoices for payment (POST /api/v1/invoices/{id}/status)",
            "Sends invoice queries to suppliers (recorded in the workforce schema)"),
    write_role="SVC_AP_INVOICE_STATUS",
    approver_role="AP_MANAGE",
    approver_label="AP manager (AP_MANAGE)",
    toolbox=TOOLS,
    prompt_file=Path(__file__).with_name("prompt.md"),
    proposal_schema=PROPOSAL_SCHEMA,
    prepare=prepare,
    plan=plan,
    execute=execute,
    edit_fields=edit_fields,
    apply_edits=apply_edits,
    default_cron="15 8,14 * * 1-5",
    watch_minutes=None,
    escalate_after_minutes=480,
    expire_after_hours=72,
    minutes_saved_per_action=12,
    autonomy=("Approves an invoice on its own only when the ERP's three-way match is clean, it is within the auto-approval "
              "limit, every line is on the purchase order and there is no possible duplicate.",
              "Asks an AP manager before approving anything else, and never approves an invoice whose match fails.",
              "Writes to the supplier about a mismatch on its own; never posts or pays an invoice."),
    view_roles=("AP_VIEW",),
    settings=settings,
)
