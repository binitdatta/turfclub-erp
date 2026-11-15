"""/usage - what TurfBot costs and what it looked up, for TC_ADMIN and TC_AUDITOR."""
from __future__ import annotations

import io
from datetime import datetime, timedelta, timezone
from decimal import Decimal

from flask import Blueprint, Response, abort, render_template, request
from openpyxl import Workbook
from openpyxl.styles import Font, PatternFill

from .. import db
from ..auth.session import roles_required
from ..chat import store

bp = Blueprint("admin", __name__, url_prefix="/usage")
AUDIT = ("TC_ADMIN", "TC_AUDITOR")


def _days() -> int:
    try:
        return max(1, min(int(request.args.get("days", 30)), 366))
    except ValueError:
        return 30


def _since(days: int) -> datetime:
    return (datetime.now(timezone.utc) - timedelta(days=days)).replace(tzinfo=None)


def _summary(since: datetime) -> dict:
    row = db.one("SELECT COUNT(*) AS api_calls, COALESCE(SUM(input_tokens),0) AS input_tokens, "
                 "COALESCE(SUM(output_tokens),0) AS output_tokens, COALESCE(SUM(cache_creation_tokens),0) AS cache_write, "
                 "COALESCE(SUM(cache_read_tokens),0) AS cache_read, COALESCE(SUM(cost_usd),0) AS cost, "
                 "COUNT(DISTINCT user_name) AS users, COUNT(DISTINCT conversation_id) AS conversations, "
                 "COALESCE(AVG(latency_ms),0) AS avg_latency FROM llm_usage WHERE created_at >= %s", (since,))
    q = db.one("SELECT COUNT(*) AS questions FROM message m WHERE m.role = 'USER' AND m.created_at >= %s", (since,))
    t = db.one("SELECT COUNT(*) AS tool_calls, COALESCE(SUM(status = 'DENIED'),0) AS denied, "
               "COALESCE(SUM(status = 'ERROR'),0) AS errors FROM tool_call WHERE created_at >= %s", (since,))
    prompt = int(row["input_tokens"]) + int(row["cache_write"]) + int(row["cache_read"])
    row.update(q)
    row.update(t)
    row["cache_hit_pct"] = round(100.0 * int(row["cache_read"]) / prompt, 1) if prompt else 0.0
    row["cost_per_question"] = (Decimal(row["cost"]) / row["questions"]).quantize(Decimal("0.0001")) if row["questions"] else Decimal(0)
    return row


def _by_day(since):
    return db.query("SELECT DATE(created_at) AS day, COUNT(*) AS api_calls, SUM(input_tokens) AS input_tokens, "
                    "SUM(output_tokens) AS output_tokens, SUM(cache_creation_tokens) AS cache_write, "
                    "SUM(cache_read_tokens) AS cache_read, SUM(cost_usd) AS cost FROM llm_usage WHERE created_at >= %s "
                    "GROUP BY DATE(created_at) ORDER BY day DESC", (since,))


def _by_user(since):
    return db.query("SELECT u.user_name, COUNT(*) AS api_calls, COUNT(DISTINCT u.conversation_id) AS conversations, "
                    "COUNT(DISTINCT u.message_id) AS answers, SUM(u.input_tokens + u.cache_creation_tokens + u.cache_read_tokens) "
                    "AS prompt_tokens, SUM(u.output_tokens) AS output_tokens, SUM(u.cost_usd) AS cost "
                    "FROM llm_usage u WHERE u.created_at >= %s GROUP BY u.user_name ORDER BY cost DESC", (since,))


def _by_model(since):
    return db.query("SELECT model, COUNT(*) AS api_calls, SUM(cost_usd) AS cost FROM llm_usage WHERE created_at >= %s "
                    "GROUP BY model ORDER BY cost DESC", (since,))


def _tools(since):
    return db.query("SELECT tool_name, module_code, COUNT(*) AS calls, SUM(status = 'OK') AS ok, SUM(status = 'DENIED') AS denied, "
                    "SUM(status = 'ERROR') AS errors, ROUND(AVG(duration_ms)) AS avg_ms, SUM(COALESCE(result_rows,0)) AS rows_returned "
                    "FROM tool_call WHERE created_at >= %s GROUP BY tool_name, module_code ORDER BY calls DESC", (since,))


def _recent_calls(since, status: str | None):
    sql = ("SELECT t.id, t.created_at, c.user_name, t.conversation_id, t.tool_name, t.module_code, t.arguments, t.status, "
           "t.result_rows, t.duration_ms, t.error FROM tool_call t JOIN conversation c ON c.id = t.conversation_id "
           "WHERE t.created_at >= %s")
    args: list = [since]
    if status in ("OK", "DENIED", "ERROR"):
        sql += " AND t.status = %s"
        args.append(status)
    return db.query(sql + " ORDER BY t.id DESC LIMIT 100", args)


@bp.get("")
@roles_required(*AUDIT)
def dashboard():
    days = _days()
    since = _since(days)
    status = request.args.get("status") or None
    return render_template("usage.html", days=days, summary=_summary(since), by_day=_by_day(since), by_user=_by_user(since),
                           by_model=_by_model(since), tools=_tools(since), recent=_recent_calls(since, status), status=status)


@bp.get("/conversations/<int:conversation_id>")
@roles_required(*AUDIT)
def conversation(conversation_id: int):
    conv = store.conversation(conversation_id)
    if conv is None:
        abort(404)
    calls = store.tool_calls(conversation_id)
    usage = db.query("SELECT * FROM llm_usage WHERE conversation_id = %s ORDER BY id", (conversation_id,))
    by_message: dict = {}
    for c in calls:
        by_message.setdefault(c["message_id"], []).append(c)
    return render_template("transcript.html", conv=conv, messages=store.messages(conversation_id), by_message=by_message,
                           usage=usage, total_cost=sum((u["cost_usd"] for u in usage), Decimal(0)))


@bp.get("/export.xlsx")
@roles_required(*AUDIT)
def export():
    days = _days()
    since = _since(days)
    wb = Workbook()
    sheets = [("By day", _by_day(since)), ("By user", _by_user(since)), ("By tool", _tools(since)),
              ("Tool calls", _recent_calls(since, None))]
    wb.remove(wb.active)
    for title, rows in sheets:
        ws = wb.create_sheet(title)
        ws.append([f"TurfBot usage - last {days} days"])
        ws["A1"].font = Font(bold=True, size=13, color="0B1F4B")
        ws.append([])
        cols = list(rows[0].keys()) if rows else ["(no data)"]
        ws.append(cols)
        for cell in ws[3]:
            cell.font = Font(bold=True, color="FFFFFF")
            cell.fill = PatternFill("solid", fgColor="3B5BFD")
        for r in rows:
            ws.append([_xl(r[c]) for c in cols])
        for i, c in enumerate(cols, start=1):
            ws.column_dimensions[ws.cell(row=3, column=i).column_letter].width = max(12, min(len(c) + 4, 40))
        ws.freeze_panes = "A4"
    buf = io.BytesIO()
    wb.save(buf)
    return Response(buf.getvalue(), mimetype="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                    headers={"Content-Disposition": f'attachment; filename="turfbot-usage-{days}d.xlsx"'})


def _xl(v):
    if isinstance(v, Decimal):
        return float(v)
    if isinstance(v, (bytes, bytearray)):
        return v.decode("utf-8", "replace")
    return v
