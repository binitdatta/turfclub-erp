"""Runs one tool call: permission check, argument validation, the API call, and shaping the result for the model."""
from __future__ import annotations

import inspect
import json
import logging
import time
from dataclasses import dataclass
from typing import Any

from ..integration.api import ApiError
from .tools import REGISTRY, ToolContext, ToolInputError, ToolSpec

log = logging.getLogger(__name__)


@dataclass
class ToolOutcome:
    tool_use_id: str
    name: str
    module: str
    arguments: dict[str, Any]
    status: str                  # OK / DENIED / ERROR
    rows: int | None
    model_text: str              # what the model sees (truncated JSON or an error sentence)
    stored_json: str | None      # full result kept for the Excel export
    error: str | None
    duration_ms: int
    truncated: bool = False


def _dumps(value: Any) -> str:
    return json.dumps(value, ensure_ascii=False, default=str, separators=(",", ":"))


def count_rows(result: Any) -> int:
    if isinstance(result, list):
        return len(result)
    if isinstance(result, dict):
        lists = [len(v) for v in result.values() if isinstance(v, list) and v and isinstance(v[0], dict)]
        if lists:
            return max(lists)
        return 0 if result.get("found") is False and not result.get("candidates") else 1
    return 0 if result is None else 1


def _cut(value: Any, max_rows: int) -> tuple[Any, bool]:
    """Cuts every list longer than max_rows (recursively)."""
    if isinstance(value, list):
        cut = len(value) > max_rows
        items = []
        for v in value[:max_rows]:
            nv, c = _cut(v, max_rows)
            items.append(nv)
            cut = cut or c
        return items, cut
    if isinstance(value, dict):
        out, cut = {}, False
        for k, v in value.items():
            out[k], c = _cut(v, max_rows)
            cut = cut or c
        return out, cut
    return value, False


def shape_for_model(result: Any, max_rows: int, max_chars: int) -> tuple[str, bool]:
    total = count_rows(result)
    rows = max_rows
    while True:
        shaped, cut = _cut(result, rows)
        if cut:
            shaped = {"truncated": True, "rowCount": total,
                      "note": f"Only the first {rows} rows of each list are included. Tell the user and suggest a narrower question.",
                      "data": shaped}
        text = _dumps(shaped)
        if len(text) <= max_chars or rows <= 5:
            break
        rows = max(rows // 2, 5)
    if len(text) > max_chars:
        return text[:max_chars] + ' ...[cut: the result is too large; ask a narrower question]', True
    return text, cut


def run_tool(call: dict[str, Any], allowed: dict[str, ToolSpec], ctx: ToolContext) -> ToolOutcome:
    name = call.get("name") or ""
    args = call.get("args") or {}
    tool_use_id = call.get("id") or ""
    spec = REGISTRY.get(name)
    started = time.monotonic()

    def outcome(status, text, rows=None, stored=None, error=None, truncated=False):
        return ToolOutcome(tool_use_id, name, spec.module if spec else "UNKNOWN", args, status, rows, text, stored, error,
                           int((time.monotonic() - started) * 1000), truncated)

    if spec is None:
        return outcome("ERROR", f"Unknown tool '{name}'.", error="unknown tool")
    if name not in allowed or not spec.allowed(ctx.user.roles):
        log.warning("DENIED tool %s for %s", name, ctx.user.username)
        return outcome("DENIED", f"Access denied: {ctx.user.name}'s roles do not include the "
                                 f"{ctx.cfg.module_name(spec.module) if spec.module in _modules() else spec.module} module. "
                                 f"Tell the user this data is outside their access.", error="role check failed")
    params = inspect.signature(spec.fn).parameters
    unknown = [k for k in args if k not in params]
    if unknown:
        return outcome("ERROR", f"Unknown argument(s) {unknown} for {name}; allowed: {list(spec.properties)}.",
                       error=f"unknown arguments {unknown}")
    try:
        result = spec.fn(ctx, **args)
    except ToolInputError as e:
        return outcome("ERROR", f"Invalid input: {e}", error=str(e))
    except ApiError as e:
        return outcome("ERROR", f"The lookup failed: {e}", error=str(e))
    except TypeError as e:
        return outcome("ERROR", f"Invalid arguments for {name}: {e}", error=str(e))
    except Exception as e:  # noqa: BLE001 - a broken tool must not break the chat
        log.exception("Tool %s failed", name)
        return outcome("ERROR", f"The lookup failed with an internal error ({e.__class__.__name__}).", error=repr(e)[:900])

    text, truncated = shape_for_model(result, ctx.cfg.TOOL_RESULT_MAX_ROWS, ctx.cfg.TOOL_RESULT_MAX_CHARS)
    stored = _dumps(result)
    if len(stored) > ctx.cfg.STORED_RESULT_MAX_CHARS:
        stored = _dumps({"truncated": True, "note": "result too large to keep", "preview": text})
    return outcome("OK", text, rows=count_rows(result), stored=stored, truncated=truncated)


def _modules():
    from ..config import MODULES
    return MODULES
