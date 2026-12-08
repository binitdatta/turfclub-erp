"""The wire view of the AI employees (training): every HTTP call they made, exactly as it travelled - the Claude
Messages API calls (api_exchange) and the ERP and Keycloak calls (http_exchange).

  /api-calls                     every captured call you may see, newest first (filter by employee, run, kind)
  /api-calls/<id>                one call in full: request line, headers, body (readable, pretty, raw bytes), the
                                 anatomy of the request (model, system, tools, messages - and which messages are new
                                 since the previous call), the response headers, every streamed event, and the final
                                 message the SDK assembled from them
  /api-calls/<id>.json           the whole exchange as one JSON document (download)
  /api-calls/<id>.curl           the same request as a curl command (the API key as $ANTHROPIC_API_KEY)
  /http-calls/<id>               one ERP or Keycloak call in full: request line, query parameters, headers, the bearer
                                 token's claims (who is calling, with which roles), bodies, and WHY it was made - the tool
                                 Claude asked for, prepare(), or the executor carrying out an approved action
  /http-calls/<id>.json / .curl  the same as a download / a curl command (the token as $TOKEN)
Visible to whoever may see the run (approvers, view roles, TC_ADMIN, TC_AUDITOR). The API key is never stored."""
from __future__ import annotations

import json
import shlex
from typing import Any

from flask import Blueprint, Response, abort, render_template, request

from ...platform.capture import Headers, assemble, parse_sse
from ..access import cfg, db, require_visible, roster, visible_codes
from ..auth.session import current_user, login_required
from ..readable import block
from . import wire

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


KINDS = ("CLAUDE", "ERP", "KEYCLOAK")


@bp.get("/api-calls")
@login_required
def index():
    user = current_user()
    codes = visible_codes(user)
    if not codes:
        abort(403)
    employee = request.args.get("employee") or None
    run_id = request.args.get("run", type=int)
    kind = request.args.get("kind") if request.args.get("kind") in KINDS else None
    page = max(request.args.get("page", 1, type=int) or 1, 1)
    where, args = [f"x.employee_code IN ({', '.join(['%s'] * len(codes))})"], list(codes)
    if employee:
        where.append("x.employee_code = %s")
        args.append(employee)
    if run_id:
        where.append("x.run_id = %s")
        args.append(run_id)
    clause = " AND ".join(where)
    parts, params = [], []
    if kind in (None, "CLAUDE"):
        parts.append(
            "SELECT 'CLAUDE' AS kind, x.id, x.started_at, x.employee_code, x.run_id, x.round_no, x.attempt, x.method, x.url, "
            "x.status_code, x.request_bytes, x.response_bytes, x.duration_ms, NULL AS phase, NULL AS tool_name, "
            "NULL AS action_key, "
            "(SELECT u.stop_reason FROM llm_usage u WHERE u.run_id = x.run_id AND u.round_no = x.round_no LIMIT 1) AS stop_reason, "
            "(SELECT u.cost_usd FROM llm_usage u WHERE u.run_id = x.run_id AND u.round_no = x.round_no LIMIT 1) AS cost "
            f"FROM api_exchange x WHERE {clause}")
        params += args
    if kind in (None, "ERP", "KEYCLOAK") and wire.has_wire():
        target = " AND x.target = %s" if kind else ""
        parts.append(
            "SELECT x.target AS kind, x.id, x.started_at, x.employee_code, x.run_id, NULL AS round_no, NULL AS attempt, x.method, "
            "x.url, x.status_code, x.request_bytes, x.response_bytes, x.duration_ms, x.phase, x.tool_name, x.action_key, "
            "NULL AS stop_reason, NULL AS cost "
            f"FROM http_exchange x WHERE {clause}{target}")
        params += args + ([kind] if kind else [])
    calls, total = [], 0
    if parts:
        union = " UNION ALL ".join(parts)
        total = int(db().scalar(f"SELECT COUNT(*) AS n FROM ({union}) t", params) or 0)
        calls = wire.decorate(db().query(f"{union} ORDER BY started_at DESC, id DESC LIMIT %s OFFSET %s",
                                         params + [PAGE, (page - 1) * PAGE]))
    return render_template("api_calls.html", calls=calls, total=total, page=page, pages=max((total + PAGE - 1) // PAGE, 1),
                           employee=employee, run_id=run_id, kind=kind, kinds=KINDS, codes=codes, roster=roster(),
                           has_wire=wire.has_wire())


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
        resp_readable=block(resp_json) if resp_json is not None else None, usage=usage, is_stream=bool(events),
        line=wire.timeline(x["run_id"]))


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


# ---------------------------------------------------------------------------------------------- ERP and Keycloak calls
def _http_or_404(call_id: int) -> dict:
    if not wire.has_wire():
        abort(404)
    row = db().one("SELECT * FROM http_exchange WHERE id = %s", (call_id,))
    if row is None:
        abort(404)
    require_visible(current_user(), row["employee_code"])
    return row


def _readable(text: str | None) -> tuple[str | None, str | None]:
    """(readable, raw) of a body: JSON is rendered readable, anything else is shown as it is."""
    data = _json(text)
    return (block(data) if data is not None else None), text


def _why(h: dict, e) -> dict:
    """Why this call was made, in the words of the run."""
    why: dict[str, Any] = {"kind": h["phase"] or ""}
    if h["target"] == "KEYCLOAK":
        why["kind"] = "token" if h["method"] == "POST" else "discovery"
        return why
    if h["tool_use_id"]:
        t = db().one("SELECT id, round_no, tool_name, arguments, status, result_rows FROM tool_call WHERE run_id = %s "
                     "AND tool_use_id = %s", (h["run_id"], h["tool_use_id"]))
        why["kind"] = "tool"
        why["tool"] = t
        if t:
            why["args"] = _json(t["arguments"]) if isinstance(t["arguments"], str) else t["arguments"]
            asked = db().one("SELECT id FROM api_exchange WHERE run_id = %s AND round_no = %s ORDER BY attempt DESC LIMIT 1",
                             (h["run_id"], t["round_no"]))
            answered = db().one("SELECT id FROM api_exchange WHERE run_id = %s AND round_no = %s ORDER BY attempt LIMIT 1",
                                (h["run_id"], t["round_no"] + 1))
            why["asked_in"] = asked["id"] if asked else None
            why["answered_in"] = answered["id"] if answered else None
            why["round"] = t["round_no"]
        return why
    if h["action_key"]:
        why["kind"] = "action"
        why["action"] = db().one("SELECT a.id, a.kind, a.mode, a.title, a.status, a.erp_reference, ap.decided_name "
                                 "FROM action a LEFT JOIN approval ap ON ap.id = a.approval_id "
                                 "WHERE a.run_id = %s AND a.action_key = %s", (h["run_id"], h["action_key"]))
    return why


@bp.get("/http-calls/<int:call_id>")
@login_required
def http_detail(call_id: int):
    h = _http_or_404(call_id)
    e = roster()[h["employee_code"]]
    line = wire.timeline(h["run_id"])
    pos = next((i for i, r in enumerate(line) if r["kind"] != "CLAUDE" and r["id"] == h["id"]), 0)
    req_headers = _headers(h["request_headers"])
    resp_headers = _headers(h["response_headers"])
    claims = _json(h["auth_claims"]) if isinstance(h["auth_claims"], str) else h["auth_claims"]
    req_readable, req_raw = _readable(h["request_body"])
    resp_readable, resp_raw = _readable(h["response_body"])
    kind = h["target"]
    return render_template(
        "http_call.html", h=h, e=e, where=wire.where(kind, h["url"]), path=wire.short_path(kind, h["url"]),
        step=wire.step_label({**h, "kind": kind}), query=wire.WireQuery(h["url"]), req_headers=req_headers,
        resp_headers=resp_headers, claims=claims, claims_summary=wire.claims_summary(claims),
        claims_readable=block(claims) if claims else None, req_readable=req_readable, req_raw=req_raw,
        resp_readable=resp_readable, resp_raw=resp_raw, why=_why(h, e), line=line, pos=pos,
        prev=line[pos - 1] if pos > 0 else None, next=line[pos + 1] if pos + 1 < len(line) else None)


@bp.get("/http-calls/<int:call_id>.json")
@login_required
def http_download(call_id: int):
    h = _http_or_404(call_id)
    doc = {
        "id": h["id"], "employee": h["employee_code"], "run": h["run_id"], "target": h["target"], "phase": h["phase"],
        "tool": h["tool_name"], "toolUseId": h["tool_use_id"], "action": h["action_key"],
        "startedAt": h["started_at"].isoformat() if h["started_at"] else None, "durationMs": h["duration_ms"],
        "request": {"method": h["method"], "url": h["url"], "headers": _headers(h["request_headers"]),
                    "body": _json(h["request_body"]) if _json(h["request_body"]) is not None else h["request_body"]},
        "authClaims": _json(h["auth_claims"]) if isinstance(h["auth_claims"], str) else h["auth_claims"],
        "response": {"status": h["status_code"], "headers": _headers(h["response_headers"]),
                     "body": _json(h["response_body"]) if _json(h["response_body"]) is not None else h["response_body"]},
        "error": h["error"],
    }
    return Response(json.dumps(doc, indent=2, ensure_ascii=False, default=str), mimetype="application/json",
                    headers={"Content-Disposition": f"attachment; filename=http-call-{h['id']}-{h['employee_code']}.json"})


@bp.get("/http-calls/<int:call_id>.curl")
@login_required
def http_curl(call_id: int):
    h = _http_or_404(call_id)
    e = roster()[h["employee_code"]]
    lines = [f"curl {shlex.quote(h['url'])} \\", f"  -X {h['method']} \\"]
    for k, v in _headers(h["request_headers"]).items():
        low = k.lower()
        if low in SKIP_HEADERS or low == "user-agent":
            continue
        if low == "authorization":
            lines.append('  -H "Authorization: Bearer $TOKEN" \\' if v.lower().startswith("bearer")
                         else f'  -u "{e.client_id}:$CLIENT_SECRET" \\')
            continue
        lines.append(f"  -H {shlex.quote(f'{k}: {v}')} \\")
    if h["request_body"]:
        lines.append(f"  --data-raw {shlex.quote(h['request_body'])}")
    else:
        lines[-1] = lines[-1].rstrip(" \\")
    head = (f"# HTTP call #{h['id']} of {e.name} ({h['employee_code']}), run {h['run_id']}, as the workforce sent it.\n"
            f"# Get a token for its service account first (the client secret is in Keycloak, client {e.client_id}):\n"
            f"#   TOKEN=$(curl -s -u \"{e.client_id}:$CLIENT_SECRET\" -d grant_type=client_credentials \\\n"
            f"#     \"{cfg().KEYCLOAK_ISSUER}/protocol/openid-connect/token\" | python3 -c 'import sys,json;"
            f"print(json.load(sys.stdin)[\"access_token\"])')\n")
    return Response(head + "\n".join(lines) + "\n", mimetype="text/plain",
                    headers={"Content-Disposition": f"inline; filename=http-call-{h['id']}.sh"})
