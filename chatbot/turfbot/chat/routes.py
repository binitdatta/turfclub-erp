"""Chat page, the streaming chat endpoint (Server-Sent Events), conversation history and Excel export."""
from __future__ import annotations

import json
import logging
import time
from datetime import datetime
from zoneinfo import ZoneInfo

from flask import Blueprint, Response, abort, current_app, jsonify, render_template, request, stream_with_context
from langchain_core.messages import HumanMessage

from ..agent.graph import AgentRun, default_model_factory, run_agent
from ..agent.prompts import request_context
from ..agent.tools import ToolContext, tools_for
from ..auth.session import current_user, login_required
from ..integration import api_client
from . import errors, store
from .export import workbook_bytes

log = logging.getLogger(__name__)
bp = Blueprint("chat", __name__)

SUGGESTIONS = [
    ("RACING", "Race card for Saturday"),
    ("AP", "Outstanding payables for Prairie Feed"),
    ("INVENTORY", "Items below reorder point"),
    ("AUDIT", "Who changed Blue Ridge Bloodstock's address last week?"),
    ("AR", "What does Blue Ridge Bloodstock owe us?"),
    ("TREASURY", "What is our cash position?"),
    ("HORSE", "Which horses are active, and who owns them?"),
    ("MEMBERSHIP", "Which members are expiring this month?"),
]


def _cfg():
    return current_app.config["TURFBOT"]


def _model():
    model = current_app.extensions.get("turfbot.model")
    if model is None:
        factory = current_app.config.get("agent_model_factory") or default_model_factory
        model = factory(_cfg())
        current_app.extensions["turfbot.model"] = model
    return model


def _club_now() -> datetime:
    clock = current_app.config.get("clock")
    return clock() if clock else datetime.now(ZoneInfo(_cfg().CLUB_TIMEZONE))


def _modules(tools) -> list[str]:
    seen: list[str] = []
    for t in tools:
        if t.module not in seen:
            seen.append(t.module)
    return seen


def _own_conversation(conversation_id: int) -> dict:
    conv = store.conversation(conversation_id)
    if conv is None or conv["archived"]:
        abort(404)
    if conv["user_name"] != current_user().username:
        abort(403)
    return conv


def _sse(event: str, data: dict) -> str:
    return f"event: {event}\ndata: {json.dumps(data, default=str, ensure_ascii=False)}\n\n"


@bp.get("/chat")
@login_required
def index():
    user = current_user()
    tools = tools_for(user.roles)
    modules = _modules(tools)
    suggestions = [q for m, q in SUGGESTIONS if (m == "AUDIT" and user.is_auditor_or_admin) or m in modules][:6]
    return render_template("chat.html", conversations=store.conversations(user.username), tools=tools, modules=modules,
                           suggestions=suggestions, has_api_key=bool(_cfg().ANTHROPIC_API_KEY)
                           or "agent_model_factory" in current_app.config)


@bp.get("/api/conversations")
@login_required
def list_conversations():
    return jsonify([{"id": c["id"], "title": c["title"], "updatedAt": c["updated_at"]}
                    for c in store.conversations(current_user().username)])


@bp.get("/api/conversations/<int:conversation_id>")
@login_required
def get_conversation(conversation_id: int):
    conv = _own_conversation(conversation_id)
    return jsonify(_transcript(conv))


def _transcript(conv: dict) -> dict:
    calls = store.tool_calls(conv["id"])
    by_message: dict[int | None, list] = {}
    for c in calls:
        by_message.setdefault(c["message_id"], []).append({
            "toolCallId": c["id"], "name": c["tool_name"], "module": c["module_code"], "status": c["status"],
            "rows": c["result_rows"], "ms": c["duration_ms"], "error": c["error"],
            "args": json.loads(c["arguments"]) if c["arguments"] else {}})
    return {"id": conv["id"], "title": conv["title"], "model": conv["model"], "user": conv["user_name"],
            "messages": [{"id": m["id"], "role": m["role"], "content": m["content"], "error": m["error"],
                          "createdAt": m["created_at"], "tools": by_message.get(m["id"], [])}
                         for m in store.messages(conv["id"])]}


@bp.post("/api/conversations/<int:conversation_id>/archive")
@login_required
def archive_conversation(conversation_id: int):
    _own_conversation(conversation_id)
    store.archive(conversation_id)
    return jsonify(ok=True)


@bp.post("/api/chat")
@login_required
def chat():
    cfg = _cfg()
    user = current_user()
    body = request.get_json(silent=True) or {}
    question = str(body.get("message") or "").strip()
    if not question:
        return jsonify(error="empty", message="Type a question first."), 400
    if len(question) > cfg.QUESTION_MAX_CHARS:
        return jsonify(error="too_long", message=f"Questions are limited to {cfg.QUESTION_MAX_CHARS} characters."), 400
    if not cfg.ANTHROPIC_API_KEY and "agent_model_factory" not in current_app.config:
        return jsonify(error="no_api_key", message="ANTHROPIC_API_KEY is not set in the chatbot's .env file."), 503

    conversation_id = body.get("conversation_id")
    if conversation_id:
        conv = _own_conversation(int(conversation_id))
        conversation_id = conv["id"]
        history = store.history(conversation_id, cfg.HISTORY_TURNS)
    else:
        conversation_id = store.create_conversation(user, question.replace("\n", " ")[:80], cfg.ANTHROPIC_MODEL)
        history = []
    user_message_id = store.add_message(conversation_id, "USER", question)
    store.touch(conversation_id)

    tools = tools_for(user.roles)
    now = _club_now()
    ctx = ToolContext(api=api_client(), cfg=cfg, user=user, today=now.date(),
                      request_id=f"turfbot-{conversation_id}-{user_message_id}")
    recorder = store.DbRecorder(cfg, conversation_id, user.username)
    run = AgentRun(model=_model(), tools=tools, ctx=ctx, recorder=recorder,
                   request_context=request_context(user, _modules(tools), cfg.CLUB_TIMEZONE, now),
                   max_tool_rounds=cfg.MAX_TOOL_ROUNDS, prompt_cache=cfg.ANTHROPIC_PROMPT_CACHE)
    messages = [*history, HumanMessage(content=question)]
    title = store.conversation(conversation_id)["title"]

    @stream_with_context
    def generate():
        started = time.monotonic()
        saved = False
        try:
            yield _sse("conversation", {"id": conversation_id, "title": title, "questionId": user_message_id})
            for event in run_agent(run, messages):
                if event["event"] != "final":
                    yield _sse(event["event"], event)
                    continue
                latency = int((time.monotonic() - started) * 1000)
                message_id = store.add_message(conversation_id, "ASSISTANT", event["text"], event.get("stop_reason"),
                                               "tool budget reached" if event.get("budget_hit") else None, latency)
                recorder.attach(message_id)
                saved = True
                usage = run.usage_total
                yield _sse("done", {"messageId": message_id, "text": event["text"], "ms": latency,
                                    "rounds": event.get("rounds"), "usage": usage.as_dict(),
                                    "costUsd": float(usage.cost(cfg))})
        except Exception as exc:  # noqa: BLE001
            log.exception("Chat turn failed for %s (conversation %s)", user.username, conversation_id)
            friendly = errors.describe(exc, cfg.ANTHROPIC_MODEL)
            if not saved:
                message_id = store.add_message(conversation_id, "ASSISTANT", friendly, None, f"{exc.__class__.__name__}: {exc}",
                                               int((time.monotonic() - started) * 1000))
                recorder.attach(message_id)
                saved = True
            yield _sse("error", {"message": friendly})
        finally:
            if not saved:  # the browser went away mid-answer
                message_id = store.add_message(conversation_id, "ASSISTANT", "_The answer was interrupted._", None,
                                               "client disconnected", int((time.monotonic() - started) * 1000))
                recorder.attach(message_id)

    return Response(generate(), mimetype="text/event-stream",
                    headers={"Cache-Control": "no-cache", "X-Accel-Buffering": "no"})


@bp.get("/api/tool-calls/<int:tool_call_id>/export.xlsx")
@login_required
def export_tool_call(tool_call_id: int):
    call = store.tool_call(tool_call_id)
    if call is None:
        abort(404)
    user = current_user()
    if call["user_name"] != user.username and not user.is_auditor_or_admin:
        abort(403)
    if call["status"] != "OK" or not call["result_json"]:
        abort(404)
    data = workbook_bytes(call["tool_name"], json.loads(call["arguments"] or "{}"), call["created_at"],
                          json.loads(call["result_json"]))
    filename = f"turfbot-{call['tool_name']}-{call['id']}.xlsx"
    return Response(data, mimetype="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                    headers={"Content-Disposition": f'attachment; filename="{filename}"'})
