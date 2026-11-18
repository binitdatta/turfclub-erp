"""/usage - what the AI Workforce costs, what it did and how much of it ran without a person, for TC_ADMIN / TC_AUDITOR."""
from __future__ import annotations

import io
from datetime import datetime, timedelta, timezone
from decimal import Decimal

from flask import Blueprint, Response, render_template, request
from openpyxl import Workbook
from openpyxl.styles import Font, PatternFill

from ..access import db, roster
from ..auth.session import roles_required

bp = Blueprint("usage", __name__, url_prefix="/usage")
AUDIT = ("TC_ADMIN", "TC_AUDITOR")


def _days() -> int:
    try:
        return max(1, min(int(request.args.get("days", 30)), 366))
    except ValueError:
        return 30


def _since(days: int) -> datetime:
    return (datetime.now(timezone.utc) - timedelta(days=days)).replace(tzinfo=None)


def summary(since: datetime) -> dict:
    row = db().one("SELECT COUNT(*) AS api_calls, COALESCE(SUM(input_tokens),0) AS input_tokens, "
                   "COALESCE(SUM(output_tokens),0) AS output_tokens, COALESCE(SUM(cache_creation_tokens),0) AS cache_write, "
                   "COALESCE(SUM(cache_read_tokens),0) AS cache_read, COALESCE(SUM(cost_usd),0) AS cost, "
                   "COALESCE(AVG(latency_ms),0) AS avg_latency FROM llm_usage WHERE created_at >= %s", (since,))
    runs = db().one("SELECT COUNT(*) AS runs, COALESCE(SUM(status = 'COMPLETED'),0) AS completed, "
                    "COALESCE(SUM(status = 'NOTHING_TO_DO'),0) AS nothing, COALESCE(SUM(status = 'FAILED'),0) AS failed, "
                    "COALESCE(SUM(status = 'WAITING_APPROVAL'),0) AS waiting FROM run WHERE created_at >= %s", (since,))
    acts = db().one("SELECT COUNT(*) AS actions, COALESCE(SUM(status = 'DONE' AND mode = 'AUTO'),0) AS auto_done, "
                    "COALESCE(SUM(status = 'DONE' AND mode = 'APPROVED'),0) AS approved_done, "
                    "COALESCE(SUM(mode = 'REJECTED'),0) AS rejected, COALESCE(SUM(mode = 'EXPIRED'),0) AS expired, "
                    "COALESCE(SUM(status = 'FAILED'),0) AS failed_actions, COALESCE(SUM(mode = 'SKIPPED'),0) AS skipped "
                    "FROM action WHERE created_at >= %s", (since,))
    ap = db().one("SELECT COUNT(*) AS approvals, COALESCE(SUM(escalated_at IS NOT NULL),0) AS escalated, "
                  "AVG(CASE WHEN status IN ('APPROVED','REJECTED') THEN TIMESTAMPDIFF(MINUTE, created_at, decided_at) END) AS avg_minutes "
                  "FROM approval WHERE created_at >= %s", (since,))
    tools = db().one("SELECT COUNT(*) AS tool_calls, COALESCE(SUM(status = 'ERROR'),0) AS tool_errors FROM tool_call "
                     "WHERE created_at >= %s", (since,))
    row.update(runs)
    row.update(acts)
    row.update(ap)
    row.update(tools)
    prompt = int(row["input_tokens"]) + int(row["cache_write"]) + int(row["cache_read"])
    row["cache_hit_pct"] = round(100.0 * int(row["cache_read"]) / prompt, 1) if prompt else 0.0
    done = int(row["auto_done"]) + int(row["approved_done"])
    row["done"] = done
    row["autonomy_pct"] = round(100.0 * int(row["auto_done"]) / done, 1) if done else 0.0
    row["cost_per_action"] = (Decimal(row["cost"]) / done).quantize(Decimal("0.0001")) if done else Decimal(0)
    row["minutes_saved"] = minutes_saved(since)
    return row


def minutes_saved(since: datetime) -> int:
    """Estimated: each action carried out x the employee's minutes_saved_per_action (a person doing it by hand)."""
    total = 0
    for r in db().query("SELECT employee_code, COUNT(*) AS n FROM action WHERE status = 'DONE' AND created_at >= %s "
                        "GROUP BY employee_code", (since,)):
        e = roster().get(r["employee_code"])
        total += int(r["n"]) * (e.minutes_saved_per_action if e else 0)
    return total


def by_employee(since):
    rows = db().query(
        "SELECT r.employee_code, COUNT(*) AS runs, SUM(r.status = 'COMPLETED') AS completed, SUM(r.status = 'NOTHING_TO_DO') AS nothing, "
        "SUM(r.status = 'FAILED') AS failed, "
        "(SELECT COUNT(*) FROM action x WHERE x.employee_code = r.employee_code AND x.status = 'DONE' AND x.mode = 'AUTO' AND x.created_at >= %s) AS auto_done, "
        "(SELECT COUNT(*) FROM action x WHERE x.employee_code = r.employee_code AND x.status = 'DONE' AND x.mode = 'APPROVED' AND x.created_at >= %s) AS approved_done, "
        "(SELECT COUNT(*) FROM action x WHERE x.employee_code = r.employee_code AND x.mode IN ('REJECTED','EXPIRED') AND x.created_at >= %s) AS not_approved, "
        "(SELECT COALESCE(SUM(u.cost_usd),0) FROM llm_usage u WHERE u.employee_code = r.employee_code AND u.created_at >= %s) AS cost, "
        "(SELECT COALESCE(SUM(u.input_tokens + u.cache_creation_tokens + u.cache_read_tokens),0) FROM llm_usage u "
        " WHERE u.employee_code = r.employee_code AND u.created_at >= %s) AS prompt_tokens, "
        "(SELECT COALESCE(SUM(u.output_tokens),0) FROM llm_usage u WHERE u.employee_code = r.employee_code AND u.created_at >= %s) AS output_tokens "
        "FROM run r WHERE r.created_at >= %s GROUP BY r.employee_code ORDER BY cost DESC", (since,) * 7)
    for r in rows:
        e = roster().get(r["employee_code"])
        r["name"] = f"{e.name} - {e.title}" if e else r["employee_code"]
    return rows


def by_day(since):
    return db().query("SELECT DATE(created_at) AS day, COUNT(*) AS api_calls, COUNT(DISTINCT run_id) AS runs, "
                      "SUM(input_tokens) AS input_tokens, SUM(output_tokens) AS output_tokens, SUM(cache_creation_tokens) AS cache_write, "
                      "SUM(cache_read_tokens) AS cache_read, SUM(cost_usd) AS cost FROM llm_usage WHERE created_at >= %s "
                      "GROUP BY DATE(created_at) ORDER BY day DESC", (since,))


def by_model(since):
    return db().query("SELECT model, COUNT(*) AS api_calls, SUM(cost_usd) AS cost FROM llm_usage WHERE created_at >= %s "
                      "GROUP BY model ORDER BY cost DESC", (since,))


def by_tool(since):
    return db().query("SELECT t.tool_name, t.module_code, r.employee_code, COUNT(*) AS calls, SUM(t.status = 'OK') AS ok, "
                      "SUM(t.status = 'ERROR') AS errors, ROUND(AVG(t.duration_ms)) AS avg_ms, SUM(COALESCE(t.result_rows,0)) AS rows_returned "
                      "FROM tool_call t JOIN run r ON r.id = t.run_id WHERE t.created_at >= %s "
                      "GROUP BY t.tool_name, t.module_code, r.employee_code ORDER BY calls DESC", (since,))


def runs(since):
    return db().query("SELECT r.id, r.created_at, r.employee_code, r.trigger_type, r.triggered_by, r.status, r.rounds, r.finished_at, "
                      "(SELECT COALESCE(SUM(cost_usd),0) FROM llm_usage u WHERE u.run_id = r.id) AS cost FROM run r "
                      "WHERE r.created_at >= %s ORDER BY r.id DESC LIMIT 500", (since,))


def actions(since):
    return db().query("SELECT id, created_at, run_id, employee_code, client_id, kind, mode, status, title, erp_reference, amount, error "
                      "FROM action WHERE created_at >= %s ORDER BY id DESC LIMIT 1000", (since,))


@bp.get("")
@roles_required(*AUDIT)
def dashboard():
    days = _days()
    since = _since(days)
    return render_template("usage.html", days=days, s=summary(since), by_employee=by_employee(since), by_day=by_day(since),
                           by_model=by_model(since), tools=by_tool(since))


@bp.get("/export.xlsx")
@roles_required(*AUDIT)
def export():
    days = _days()
    since = _since(days)
    s = summary(since)
    wb = Workbook()
    wb.remove(wb.active)
    sheets = [("Summary", [{"metric": k, "value": v} for k, v in s.items()]), ("By employee", by_employee(since)),
              ("By day", by_day(since)), ("By tool", by_tool(since)), ("Runs", runs(since)), ("Actions", actions(since))]
    for title, rows in sheets:
        ws = wb.create_sheet(title)
        ws.append([f"AI Workforce usage - last {days} days"])
        ws["A1"].font = Font(bold=True, size=13, color="10243E")
        ws.append([])
        cols = list(rows[0].keys()) if rows else ["(no data)"]
        ws.append(cols)
        for cell in ws[3]:
            cell.font = Font(bold=True, color="FFFFFF")
            cell.fill = PatternFill("solid", fgColor="0D6EFD")
        for r in rows:
            ws.append([_xl(r[c]) for c in cols])
        for i, c in enumerate(cols, start=1):
            ws.column_dimensions[ws.cell(row=3, column=i).column_letter].width = max(12, min(len(c) + 4, 40))
        ws.freeze_panes = "A4"
    buf = io.BytesIO()
    wb.save(buf)
    return Response(buf.getvalue(), mimetype="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                    headers={"Content-Disposition": f'attachment; filename="workforce-usage-{days}d.xlsx"'})


def _xl(v):
    if isinstance(v, Decimal):
        return float(v)
    if isinstance(v, (bytes, bytearray)):
        return v.decode("utf-8", "replace")
    return v
