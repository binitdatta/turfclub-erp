"""The wire view of the AI employees (training): every Claude Messages API call they made, exactly as it travelled.

  /api-calls                     every captured call you may see, newest first (filter by employee or run)
  /api-calls/<id>                one call in full: request line, headers, body (readable, pretty, raw bytes), the
                                 anatomy of the request (model, system, tools, messages - and which messages are new
                                 since the previous call), the response headers, every streamed event, and the final
                                 message the SDK assembled from them
  /api-calls/<id>.json           the whole exchange as one JSON document (download)
  /api-calls/<id>.curl           the same request as a curl command (the API key as $ANTHROPIC_API_KEY)
Visible to whoever may see the run (approvers, view roles, TC_ADMIN, TC_AUDITOR). The API key is never stored."""
from __future__ import annotations

import json
import shlex
from typing import Any

from flask import Blueprint, Response, abort, render_template, request

from ...platform.capture import Headers, assemble, parse_sse
from ..access import db, require_visible, roster, visible_codes
from ..auth.session import current_user, login_required
from ..readable import block

bp = Blueprint("calls", __name__)
PAGE = 50
SKIP_HEADERS = {"host", "content-length", "accept-encoding", "connection"}


def _row_or_404(call_id: int) -> dict:
    row = db().one("SELECT * FROM api_exchange WHERE id = %s", (call_id,))
    if row is None:
        abort(404)
    require_visible(current_user(), row["employee_code"])
    return row


def _json(text: str | None) -> Any:
    if not text:
        return None
    try:
        return json.loads(text)
    except ValueError:
        return None


def _headers(value) -> Headers:
    v = _json(value) if isinstance(value, str) else value
    return Headers(v or {})                         # case-insensitive lookups: servers send Content-Type or content-type


def _blocks(content) -> list[str]:
    if isinstance(content, str):
        return ["text"]
    return [b.get("type", "?") for b in content or [] if isinstance(b, dict)]


def _preview(content, limit: int = 140) -> str:
    if isinstance(content, str):
        text = content
    else:
        parts = []
        for b in content or []:
            if not isinstance(b, dict):
                continue
            if b.get("type") == "text":
                parts.append(b.get("text") or "")
            elif b.get("type") == "tool_use":
                parts.append(f"{b.get('name')}({json.dumps(b.get('input'), ensure_ascii=False)})")
            elif b.get("type") == "tool_result":
                c = b.get("content")
                parts.append("result: " + (c if isinstance(c, str) else json.dumps(c, ensure_ascii=False)))
        text = " | ".join(parts)
    text = " ".join(text.split())
    return text[:limit] + ("..." if len(text) > limit else "")


def anatomy(body: dict, previous: dict | None) -> dict:
    """What a learner should notice in the request body."""
    system = body.get("system")
    if isinstance(system, str):
        system = [{"type": "text", "text": system}]
    tools = body.get("tools") or []
    messages = body.get("messages") or []
    known = len((previous or {}).get("messages") or [])
    return {
        "settings": {k: body[k] for k in ("model", "max_tokens", "stream", "temperature", "top_p", "tool_choice", "thinking",
                                          "metadata", "stop_sequences") if k in body},
        "system": [{"chars": len(b.get("text") or ""), "cached": "cache_control" in b,
                    "preview": _preview([b], 160)} for b in (system or []) if isinstance(b, dict)],
        "tools": [{"name": t.get("name"), "cached": "cache_control" in t,
                   "params": sorted(((t.get("input_schema") or {}).get("properties") or {}).keys()),
                   "required": (t.get("input_schema") or {}).get("required") or []} for t in tools if isinstance(t, dict)],
        "messages": [{"no": i + 1, "role": m.get("role"), "blocks": _blocks(m.get("content")), "preview": _preview(m.get("content")),
                      "new": previous is not None and i >= known} for i, m in enumerate(messages) if isinstance(m, dict)],
        "new_count": max(len(messages) - known, 0) if previous is not None else None,
    }


@bp.get("/api-calls")
@login_required
def index():
    user = current_user()
    codes = visible_codes(user)
    if not codes:
        abort(403)
    employee = request.args.get("employee") or None
    run_id = request.args.get("run", type=int)
    page = max(request.args.get("page", 1, type=int) or 1, 1)
    where, args = [f"x.employee_code IN ({', '.join(['%s'] * len(codes))})"], list(codes)
    if employee:
        where.append("x.employee_code = %s")
        args.append(employee)
    if run_id:
        where.append("x.run_id = %s")
        args.append(run_id)
    clause = " AND ".join(where)
    total = int(db().scalar(f"SELECT COUNT(*) AS n FROM api_exchange x WHERE {clause}", args) or 0)
    calls = db().query(
        f"SELECT x.id, x.created_at, x.employee_code, x.run_id, x.round_no, x.attempt, x.method, x.url, x.status_code, "
        f"x.request_bytes, x.response_bytes, x.duration_ms, x.request_id, x.error, "
        f"(SELECT u.stop_reason FROM llm_usage u WHERE u.run_id = x.run_id AND u.round_no = x.round_no LIMIT 1) AS stop_reason, "
        f"(SELECT u.cost_usd FROM llm_usage u WHERE u.run_id = x.run_id AND u.round_no = x.round_no LIMIT 1) AS cost "
        f"FROM api_exchange x WHERE {clause} ORDER BY x.id DESC LIMIT %s OFFSET %s", args + [PAGE, (page - 1) * PAGE])
    return render_template("api_calls.html", calls=calls, total=total, page=page, pages=max((total + PAGE - 1) // PAGE, 1),
                           employee=employee, run_id=run_id, codes=codes, roster=roster())


@bp.get("/api-calls/<int:call_id>")
@login_required
def detail(call_id: int):
    x = _row_or_404(call_id)
    e = roster()[x["employee_code"]]
    siblings = db().query("SELECT id, round_no, attempt, status_code FROM api_exchange WHERE run_id = %s ORDER BY id", (x["run_id"],))
    ids = [s["id"] for s in siblings]
    pos = ids.index(x["id"])
    prev_row = db().one("SELECT request_body FROM api_exchange WHERE id = %s", (ids[pos - 1],)) if pos > 0 else None

    req_body = _json(x["request_body"])
    req_headers = _headers(x["request_headers"])
    resp_headers = _headers(x["response_headers"])
    content_type = (resp_headers.get("content-type") or "").lower()
    events = parse_sse(x["response_body"] or "") if "event-stream" in content_type else []
    message = assemble(events) if events else None
    resp_json = None if events else _json(x["response_body"])
    usage = db().one("SELECT * FROM llm_usage WHERE run_id = %s AND round_no = %s LIMIT 1", (x["run_id"], x["round_no"]))
    return render_template(
        "api_call.html", x=x, e=e, siblings=siblings, pos=pos,
        prev_id=ids[pos - 1] if pos > 0 else None, next_id=ids[pos + 1] if pos + 1 < len(ids) else None,
        req_headers=req_headers, resp_headers=resp_headers, req_body=req_body,
        req_readable=block(req_body) if req_body is not None else None,
        req_pretty=json.dumps(req_body, indent=2, ensure_ascii=False) if req_body is not None else None,
        anatomy=anatomy(req_body, _json(prev_row["request_body"]) if prev_row else None) if isinstance(req_body, dict) else None,
        events=[{"no": i + 1, "event": ev["event"], "readable": block(ev["data"]) if ev["data"] is not None else ""}
                for i, ev in enumerate(events)],
        event_counts=_count(events), message=message, message_readable=block(message) if message else None,
        resp_readable=block(resp_json) if resp_json is not None else None, usage=usage, is_stream=bool(events))


def _count(events: list[dict]) -> list[tuple[str, int]]:
    counts: dict[str, int] = {}
    for ev in events:
        counts[ev["event"]] = counts.get(ev["event"], 0) + 1
    return list(counts.items())


@bp.get("/api-calls/<int:call_id>.json")
@login_required
def download(call_id: int):
    x = _row_or_404(call_id)
    resp_headers = _headers(x["response_headers"])
    events = parse_sse(x["response_body"] or "") if "event-stream" in (resp_headers.get("content-type") or "").lower() else []
    doc = {
        "id": x["id"], "employee": x["employee_code"], "run": x["run_id"], "round": x["round_no"], "attempt": x["attempt"],
        "startedAt": x["started_at"].isoformat() if x["started_at"] else None, "durationMs": x["duration_ms"],
        "request": {"method": x["method"], "url": x["url"], "headers": _headers(x["request_headers"]),
                    "body": _json(x["request_body"]) if _json(x["request_body"]) is not None else x["request_body"]},
        "response": {"status": x["status_code"], "headers": resp_headers, "requestId": x["request_id"],
                     "events": events or None, "assembledMessage": assemble(events) if events else None,
                     "body": None if events else (_json(x["response_body"]) or x["response_body"])},
        "error": x["error"],
    }
    return Response(json.dumps(doc, indent=2, ensure_ascii=False, default=str), mimetype="application/json",
                    headers={"Content-Disposition": f"attachment; filename=api-call-{x['id']}-{x['employee_code']}.json"})


@bp.get("/api-calls/<int:call_id>.curl")
@login_required
def curl(call_id: int):
    x = _row_or_404(call_id)
    lines = [f"curl {shlex.quote(x['url'])} \\", f"  -X {x['method']} \\"]
    for k, v in _headers(x["request_headers"]).items():
        if k.lower() in SKIP_HEADERS or k.lower().startswith("x-stainless"):
            continue
        if k.lower() == "x-api-key":
            lines.append('  -H "x-api-key: $ANTHROPIC_API_KEY" \\')
            continue
        lines.append(f"  -H {shlex.quote(f'{k}: {v}')} \\")
    lines.append(f"  --data-raw {shlex.quote(x['request_body'] or '')}")
    text = ("# The request of API call #{id} ({emp}, run {run}, round {rnd}), as the workforce sent it.\n"
            "# Set ANTHROPIC_API_KEY first. It streams the answer back as server-sent events.\n").format(
        id=x["id"], emp=x["employee_code"], run=x["run_id"], rnd=x["round_no"]) + "\n".join(lines) + "\n"
    return Response(text, mimetype="text/plain",
                    headers={"Content-Disposition": f"inline; filename=api-call-{x['id']}.sh"})
