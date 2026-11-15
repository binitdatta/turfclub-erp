"""Persistence of conversations, messages, tool calls and LLM usage (schema `chatbot`)."""
from __future__ import annotations

import json
from typing import Any

from langchain_core.messages import AIMessage, AnyMessage, HumanMessage

from .. import db
from ..agent.executor import ToolOutcome
from ..agent.usage import Usage


def create_conversation(user, title: str, model: str) -> int:
    return db.execute("INSERT INTO conversation (user_name, display_name, title, model) VALUES (%s, %s, %s, %s)",
                      (user.username, user.name[:160], title[:200], model))


def conversation(conversation_id: int) -> dict[str, Any] | None:
    return db.one("SELECT * FROM conversation WHERE id = %s", (conversation_id,))


def conversations(username: str, limit: int = 50) -> list[dict[str, Any]]:
    return db.query("SELECT id, title, model, created_at, updated_at FROM conversation "
                    "WHERE user_name = %s AND archived = 0 ORDER BY updated_at DESC, id DESC LIMIT %s", (username, limit))


def archive(conversation_id: int) -> None:
    db.execute("UPDATE conversation SET archived = 1 WHERE id = %s", (conversation_id,))


def touch(conversation_id: int) -> None:
    db.execute("UPDATE conversation SET updated_at = CURRENT_TIMESTAMP(6) WHERE id = %s", (conversation_id,))


def add_message(conversation_id: int, role: str, content: str, stop_reason: str | None = None, error: str | None = None,
                latency_ms: int | None = None) -> int:
    return db.execute("INSERT INTO message (conversation_id, role, content, stop_reason, error, latency_ms) "
                      "VALUES (%s, %s, %s, %s, %s, %s)",
                      (conversation_id, role, content, stop_reason, (error or None) and error[:500], latency_ms))


def messages(conversation_id: int) -> list[dict[str, Any]]:
    return db.query("SELECT id, created_at, role, content, stop_reason, error, latency_ms FROM message "
                    "WHERE conversation_id = %s ORDER BY id", (conversation_id,))


def tool_calls(conversation_id: int) -> list[dict[str, Any]]:
    return db.query("SELECT id, created_at, message_id, tool_use_id, tool_name, module_code, arguments, status, result_rows, "
                    "error, duration_ms FROM tool_call WHERE conversation_id = %s ORDER BY id", (conversation_id,))


def tool_call(tool_call_id: int) -> dict[str, Any] | None:
    return db.one("SELECT t.*, c.user_name FROM tool_call t JOIN conversation c ON c.id = t.conversation_id WHERE t.id = %s",
                  (tool_call_id,))


def history(conversation_id: int, turns: int) -> list[AnyMessage]:
    """The last `turns` question / answer pairs as plain text (tool results are not replayed - the answers carry
    the data that mattered, and the model looks things up again when it needs fresh figures)."""
    rows = db.query("SELECT role, content, error FROM (SELECT id, role, content, error FROM message WHERE conversation_id = %s "
                    "ORDER BY id DESC LIMIT %s) m ORDER BY id", (conversation_id, turns * 2))
    out: list[AnyMessage] = []
    for r in rows:
        if r["role"] == "USER":
            if out and isinstance(out[-1], HumanMessage):  # the previous question got no answer
                out.pop()
            out.append(HumanMessage(content=r["content"]))
        elif out and isinstance(out[-1], HumanMessage) and not r["error"]:
            out.append(AIMessage(content=r["content"]))
        elif out and isinstance(out[-1], HumanMessage):
            out.pop()  # failed answers are dropped together with their question
    while out and not isinstance(out[0], HumanMessage):
        out.pop(0)
    if out and isinstance(out[-1], HumanMessage):
        out.pop()
    return out


class DbRecorder:
    """The agent's Recorder: writes every tool call and Messages API call as it happens (message_id is filled in
    once the answer is saved, so a crash mid-answer still leaves the trail)."""

    def __init__(self, cfg, conversation_id: int, username: str):
        self.cfg = cfg
        self.conversation_id = conversation_id
        self.username = username
        self.tool_call_ids: list[int] = []
        self.usage_ids: list[int] = []

    def tool_call(self, outcome: ToolOutcome) -> int:
        tid = db.execute("INSERT INTO tool_call (conversation_id, tool_use_id, tool_name, module_code, arguments, status, "
                         "result_rows, result_json, error, duration_ms) VALUES (%s, %s, %s, %s, %s, %s, %s, %s, %s, %s)",
                         (self.conversation_id, outcome.tool_use_id[:100], outcome.name[:80], outcome.module[:30],
                          json.dumps(outcome.arguments, default=str), outcome.status, outcome.rows, outcome.stored_json,
                          (outcome.error or None) and outcome.error[:1000], outcome.duration_ms))
        self.tool_call_ids.append(tid)
        return tid

    def usage(self, round_no: int, usage: Usage, stop_reason: str | None, request_id: str | None, latency_ms: int) -> None:
        uid = db.execute("INSERT INTO llm_usage (conversation_id, user_name, model, round_no, input_tokens, output_tokens, "
                         "cache_creation_tokens, cache_read_tokens, cost_usd, stop_reason, request_id, latency_ms) "
                         "VALUES (%s, %s, %s, %s, %s, %s, %s, %s, %s, %s, %s, %s)",
                         (self.conversation_id, self.username, self.cfg.ANTHROPIC_MODEL, round_no, usage.input_tokens,
                          usage.output_tokens, usage.cache_creation_tokens, usage.cache_read_tokens, usage.cost(self.cfg),
                          stop_reason, (request_id or None) and request_id[:100], latency_ms))
        self.usage_ids.append(uid)

    def attach(self, message_id: int) -> None:
        if self.tool_call_ids:
            db.execute(f"UPDATE tool_call SET message_id = %s WHERE id IN ({','.join(['%s'] * len(self.tool_call_ids))})",
                       (message_id, *self.tool_call_ids))
        if self.usage_ids:
            db.execute(f"UPDATE llm_usage SET message_id = %s WHERE id IN ({','.join(['%s'] * len(self.usage_ids))})",
                       (message_id, *self.usage_ids))
