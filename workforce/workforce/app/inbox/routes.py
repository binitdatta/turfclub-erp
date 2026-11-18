"""The human-in-the-loop inbox: /inbox lists what the AI employees are waiting for; /tasks/<id> shows one proposal with
its evidence, lets the approver change it, and approve or reject. A decision is recorded once (the first one wins,
guarded in SQL and by a trigger) and the paused LangGraph run is resumed to carry it out."""
from __future__ import annotations

import json
import logging

from flask import Blueprint, abort, flash, redirect, render_template, request, url_for

from ...db import from_json
from ...employees.base import EditError, PlannedAction
from ..access import db, decidable_roles, engine, roster, store, visible_codes
from ..auth.session import current_user, login_required
from ..forms import DecisionForm

log = logging.getLogger(__name__)
bp = Blueprint("inbox", __name__)


def _visible_filter(user) -> tuple[str, list]:
    codes = visible_codes(user)
    if not codes:
        return "1 = 0", []
    return f"a.employee_code IN ({', '.join(['%s'] * len(codes))})", codes


@bp.get("/inbox")
@login_required
def inbox():
    user = current_user()
    roles = decidable_roles(user)
    mine = []
    if roles:
        marks = ", ".join(["%s"] * len(roles))
        mine = db().query(f"SELECT a.*, r.trigger_type FROM approval a JOIN run r ON r.id = a.run_id WHERE a.status = 'PENDING' "
                          f"AND a.required_role IN ({marks}) ORDER BY a.escalated_at IS NULL, a.created_at", roles)
    where, args = _visible_filter(user)
    not_mine = f"AND a.required_role NOT IN ({', '.join(['%s'] * len(roles))})" if roles else ""
    others = db().query(f"SELECT a.* FROM approval a WHERE a.status = 'PENDING' AND {where} {not_mine} ORDER BY a.created_at",
                        args + roles)
    decided = db().query(f"SELECT a.* FROM approval a WHERE a.status <> 'PENDING' AND {where} ORDER BY a.decided_at DESC LIMIT 25",
                         args)
    return render_template("inbox.html", mine=mine, others=others, decided=decided, roles=roles)


def _load(approval_id: int):
    user = current_user()
    ap = store().approval(approval_id)
    if ap is None:
        abort(404)
    e = roster().get(ap["employee_code"])
    if e is None:
        abort(404)
    if not (e.visible_to(user) or user.has_any(ap["required_role"])):
        abort(403)
    return user, ap, e


def _action(ap) -> PlannedAction:
    payload = from_json(ap["payload"], {})
    return PlannedAction(ap["action_key"], ap["kind"], ap["title"], ap.get("summary") or "", payload, "APPROVAL",
                         [r for r in (ap.get("reasons") or "").split("\n") if r], float(ap["amount"]) if ap["amount"] is not None else None)


def _context(ap, e):
    run = store().run(ap["run_id"])
    tools = db().query("SELECT id, round_no, tool_name, module_code, arguments, status, result_rows, error, duration_ms "
                       "FROM tool_call WHERE run_id = %s ORDER BY id", (ap["run_id"],))
    action = store().action(ap["run_id"], ap["action_key"])
    docs = db().query("SELECT id, subject, recipient, channel, created_at FROM document WHERE action_id = %s",
                      (action["id"],)) if action else []
    siblings = db().query("SELECT id, title, status FROM approval WHERE run_id = %s AND id <> %s ORDER BY id", (ap["run_id"], ap["id"]))
    return run, tools, action, docs, siblings


@bp.get("/tasks/<int:approval_id>")
@login_required
def task(approval_id: int):
    user, ap, e = _load(approval_id)
    run, tools, action, docs, siblings = _context(ap, e)
    planned = _action(ap)
    form = DecisionForm()
    can_decide = ap["status"] == "PENDING" and user.has_any(ap["required_role"])
    return render_template("task.html", ap=ap, e=e, run=run, tools=tools, action=action, docs=docs, siblings=siblings,
                           planned=planned, payload=planned.payload, edited=from_json(ap.get("edited_payload")),
                           fields=e.edit_fields(planned) if can_decide else [], form=form, can_decide=can_decide,
                           values={}, error=None)


@bp.post("/tasks/<int:approval_id>/decide")
@login_required
def decide(approval_id: int):
    user, ap, e = _load(approval_id)
    if not user.has_any(ap["required_role"]):
        abort(403)
    form = DecisionForm()
    planned = _action(ap)
    fields = e.edit_fields(planned)

    def again(message: str, code: int = 400):
        run, tools, action, docs, siblings = _context(ap, e)
        return render_template("task.html", ap=ap, e=e, run=run, tools=tools, action=action, docs=docs, siblings=siblings,
                               planned=planned, payload=planned.payload, edited=None, fields=fields, form=form,
                               can_decide=ap["status"] == "PENDING", values=request.form, error=message), code

    if ap["status"] != "PENDING":
        flash(f"This approval was already {ap['status'].lower()} by {ap.get('decided_name') or ap.get('decided_by')}.", "warning")
        return redirect(url_for("inbox.task", approval_id=approval_id))
    if not form.validate_on_submit():
        return again("The form was not complete: " + "; ".join(f"{k}: {', '.join(v)}" for k, v in form.errors.items()))
    decision = form.decision.data
    comment = (form.comment.data or "").strip() or None
    edited = None
    if decision == "REJECT" and not comment:
        return again("Say why you reject it - the comment is kept with the decision and shown on the run.")
    if decision == "APPROVE":
        values = {f.name: request.form.get(f.name) for f in fields}
        changed = any(str(values.get(f.name) or "").replace("\r\n", "\n").strip() != str(f.value if f.value is not None else "").strip()
                      for f in fields if values.get(f.name) is not None)
        if changed:
            try:
                edited = e.apply_edits(planned, values)
            except EditError as ex:
                return again(str(ex))
            if {k: v for k, v in edited.items() if k != "edits"} == {k: v for k, v in planned.payload.items() if k != "edits"}:
                edited = None   # only formatting differed (12 vs 12.0): approve the proposal as it was
    status = "APPROVED" if decision == "APPROVE" else "REJECTED"
    if not store().decide(approval_id, status, user.username, user.name, comment, edited):
        flash("Someone else decided this approval a moment ago.", "warning")
        return redirect(url_for("inbox.task", approval_id=approval_id))
    detail = f"{status.title()} '{ap['title']}'" + (" with changes" if edited else "") + (f": {comment}" if comment else "")
    store().activity(user.username, user.name, status, ap["employee_code"], ap["run_id"], approval_id, detail)
    store().step(ap["run_id"], "decision", f"{status.title()} by {user.name}: {ap['title']}",
                 (comment or "") + (f"\nChanges: {json.dumps(edited.get('edits'))}" if edited and edited.get("edits") else ""))
    engine().resume(ap["run_id"], f"{status.lower()} by {user.username}")
    flash(f"{status.title()}. {e.name} is carrying it out now." if status == "APPROVED"
          else f"Rejected. {e.name} will not carry it out.", "success")
    return redirect(url_for("inbox.task", approval_id=approval_id))
