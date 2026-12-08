"""The audit side: every run with its full timeline (steps, tool calls with the data the model saw, LLM rounds, the
proposal, the policy's decisions, approvals and the ERP actions), the letters that were sent, and what people did."""
from __future__ import annotations

from flask import Blueprint, Response, abort, render_template, request

from ..calls.wire import timeline
from ..access import db, require_visible, roster, store, visible_codes
from ..auth.session import current_user, login_required

bp = Blueprint("activity", __name__)
PAGE = 50


def _codes_or_403(user) -> list[str]:
    codes = visible_codes(user)
    if not codes:
        abort(403)
    return codes


@bp.get("/activity")
@login_required
def index():
    user = current_user()
    codes = _codes_or_403(user)
    employee = request.args.get("employee") or None
    status = request.args.get("status") or None
    page = max(int(request.args.get("page", 1) or 1), 1)
    where, args = [f"r.employee_code IN ({', '.join(['%s'] * len(codes))})"], list(codes)
    if employee:
        where.append("r.employee_code = %s")
        args.append(employee)
    if status:
        where.append("r.status = %s")
        args.append(status)
    clause = " AND ".join(where)
    total = int(db().scalar(f"SELECT COUNT(*) AS n FROM run r WHERE {clause}", args) or 0)
    runs = db().query(
        f"SELECT r.*, (SELECT COALESCE(SUM(cost_usd), 0) FROM llm_usage u WHERE u.run_id = r.id) AS cost, "
        f"(SELECT COUNT(*) FROM action x WHERE x.run_id = r.id AND x.status = 'DONE') AS done, "
        f"(SELECT COUNT(*) FROM approval a WHERE a.run_id = r.id AND a.status = 'PENDING') AS pending "
        f"FROM run r WHERE {clause} ORDER BY r.id DESC LIMIT %s OFFSET %s", args + [PAGE, (page - 1) * PAGE])
    people = db().query(f"SELECT * FROM activity WHERE employee_code IS NULL OR employee_code IN ({', '.join(['%s'] * len(codes))}) "
                        f"ORDER BY id DESC LIMIT 30", codes)
    letters = db().query(f"SELECT id, created_at, employee_code, kind, party_name, recipient, subject, amount, channel "
                         f"FROM document WHERE employee_code IN ({', '.join(['%s'] * len(codes))}) ORDER BY id DESC LIMIT 15", codes)
    return render_template("activity.html", runs=runs, people=people, letters=letters, total=total, page=page,
                           pages=max((total + PAGE - 1) // PAGE, 1), employee=employee, status=status, codes=codes)


@bp.get("/runs/<int:run_id>")
@login_required
def run(run_id: int):
    user = current_user()
    r = store().run(run_id)
    if r is None:
        abort(404)
    require_visible(user, r["employee_code"])
    e = roster()[r["employee_code"]]
    steps = db().query("SELECT * FROM step WHERE run_id = %s ORDER BY id", (run_id,))
    tools = db().query("SELECT id, created_at, round_no, tool_name, module_code, arguments, status, result_rows, error, duration_ms, "
                       "LEFT(result_json, 600) AS preview FROM tool_call WHERE run_id = %s ORDER BY id", (run_id,))
    usage = db().query("SELECT * FROM llm_usage WHERE run_id = %s ORDER BY id", (run_id,))
    try:                                   # the wire capture (database/sql/34) - absent on an install without it
        wire = db().query("SELECT id, round_no, attempt, status_code, request_bytes, response_bytes, duration_ms "
                          "FROM api_exchange WHERE run_id = %s ORDER BY id", (run_id,))
    except Exception:  # noqa: BLE001
        wire = []
    wire_by_round = {}
    for w in wire:
        wire_by_round.setdefault(w["round_no"], w)
    approvals = store().approvals_of_run(run_id)
    actions = db().query("SELECT * FROM action WHERE run_id = %s ORDER BY id", (run_id,))
    docs = db().query("SELECT id, kind, party_name, recipient, subject, amount, channel, created_at FROM document "
                      "WHERE run_id = %s ORDER BY id", (run_id,))
    totals = {k: sum(int(u[k]) for u in usage) for k in ("input_tokens", "output_tokens", "cache_creation_tokens", "cache_read_tokens")}
    totals["cost"] = sum(float(u["cost_usd"]) for u in usage)
    return render_template("run.html", r=r, e=e, steps=steps, tools=tools, usage=usage, approvals=approvals, actions=actions,
                           docs=docs, totals=totals, wire=wire, wire_by_round=wire_by_round, line=timeline(run_id))


@bp.get("/tool-calls/<int:call_id>.json")
@login_required
def tool_call(call_id: int):
    user = current_user()
    row = db().one("SELECT t.result_json, t.tool_name, r.employee_code FROM tool_call t JOIN run r ON r.id = t.run_id "
                   "WHERE t.id = %s", (call_id,))
    if row is None:
        abort(404)
    require_visible(user, row["employee_code"])
    return Response(row["result_json"] or "null", mimetype="application/json",
                    headers={"Content-Disposition": f"inline; filename={row['tool_name']}-{call_id}.json"})


@bp.get("/documents/<int:doc_id>")
@login_required
def document(doc_id: int):
    user = current_user()
    d = db().one("SELECT * FROM document WHERE id = %s", (doc_id,))
    if d is None:
        abort(404)
    require_visible(user, d["employee_code"])
    return render_template("document.html", d=d, e=roster()[d["employee_code"]])
