"""The agent graph:  START -> agent -> (tool calls? -> tools -> agent) -> END.

* agent: Claude (ChatAnthropic, Anthropic Messages API) bound to ONLY the tools the user's roles allow, streaming
  text to the browser as it is generated. The tool definitions and the stable system block carry cache_control
  breakpoints, so repeat calls (each tool round, each follow-up question) read them from the prompt cache.
* tools: runs every tool_use block of the last answer (role check again, arguments, API call), records each call,
  and returns tool_result blocks (is_error for failures, so Claude can recover or explain).
The loop stops after MAX_TOOL_ROUNDS tool rounds: the last agent call is told to answer from what it has.
"""
from __future__ import annotations

import logging
import time
from dataclasses import dataclass, field
from typing import Annotated, Any, Callable, Iterator, Protocol, TypedDict

from langchain_core.messages import AIMessage, AnyMessage, SystemMessage, ToolMessage, message_chunk_to_message
from langgraph.config import get_stream_writer
from langgraph.graph import END, START, StateGraph
from langgraph.graph.message import add_messages

from .executor import ToolOutcome, run_tool
from .prompts import STABLE_INSTRUCTIONS
from .tools import ToolContext, ToolSpec
from .usage import Usage

log = logging.getLogger(__name__)

EPHEMERAL = {"type": "ephemeral"}
BUDGET_NOTE = ("You have used every tool call allowed for this question. Do not call tools again: answer now from the "
               "results above, and say what you could not look up.")


class AgentState(TypedDict):
    messages: Annotated[list[AnyMessage], add_messages]
    rounds: int


class Recorder(Protocol):
    def tool_call(self, outcome: ToolOutcome) -> int | None: ...

    def usage(self, round_no: int, usage: Usage, stop_reason: str | None, request_id: str | None, latency_ms: int) -> None: ...


@dataclass
class AgentRun:
    model: Any                       # a LangChain chat model with bind_tools() / stream() - ChatAnthropic in production
    tools: list[ToolSpec]
    ctx: ToolContext
    recorder: Recorder
    request_context: str
    max_tool_rounds: int = 8
    prompt_cache: bool = True
    usage_total: Usage = field(default_factory=Usage)


def anthropic_tools(tools: list[ToolSpec], cache: bool) -> list[dict[str, Any]]:
    schemas = [t.anthropic_schema() for t in sorted(tools, key=lambda t: t.name)]  # stable order = stable cache key
    if cache and schemas:
        schemas[-1] = {**schemas[-1], "cache_control": EPHEMERAL}
    return schemas


def system_message(run: AgentRun, budget_spent: bool) -> SystemMessage:
    stable = {"type": "text", "text": STABLE_INSTRUCTIONS}
    if run.prompt_cache:
        stable["cache_control"] = EPHEMERAL
    tail = run.request_context + ("\n\n" + BUDGET_NOTE if budget_spent else "")
    return SystemMessage(content=[stable, {"type": "text", "text": tail}])


def build_graph(run: AgentRun):
    allowed = {t.name: t for t in run.tools}
    bound = run.model.bind_tools(anthropic_tools(run.tools, run.prompt_cache)) if run.tools else run.model

    def agent(state: AgentState) -> dict[str, Any]:
        writer = get_stream_writer()
        budget_spent = state.get("rounds", 0) >= run.max_tool_rounds
        messages = [system_message(run, budget_spent), *state["messages"]]
        started = time.monotonic()
        merged = None
        for chunk in bound.stream(messages):
            text = chunk.text
            if text:
                writer({"event": "token", "text": text})
            merged = chunk if merged is None else merged + chunk
        if merged is None:
            raise RuntimeError("The model returned an empty stream")
        message = message_chunk_to_message(merged)
        latency = int((time.monotonic() - started) * 1000)
        usage = Usage.from_message(message)
        run.usage_total = run.usage_total + usage
        meta = getattr(message, "response_metadata", {}) or {}
        run.recorder.usage(state.get("rounds", 0) + 1, usage, meta.get("stop_reason"), message.id, latency)
        if message.tool_calls:
            writer({"event": "thinking", "text": ""})  # separates streamed preamble text from the tool chips
        return {"messages": [message]}

    def tools(state: AgentState) -> dict[str, Any]:
        writer = get_stream_writer()
        last = state["messages"][-1]
        results: list[ToolMessage] = []
        for call in last.tool_calls:
            spec = allowed.get(call["name"])
            writer({"event": "tool_start", "id": call["id"], "name": call["name"], "args": call.get("args") or {},
                    "module": spec.module if spec else None})
            outcome = run_tool(call, allowed, run.ctx)
            db_id = run.recorder.tool_call(outcome)
            writer({"event": "tool_end", "id": call["id"], "name": call["name"], "status": outcome.status,
                    "rows": outcome.rows, "ms": outcome.duration_ms, "truncated": outcome.truncated,
                    "toolCallId": db_id, "error": outcome.error if outcome.status != "OK" else None})
            results.append(ToolMessage(content=outcome.model_text, tool_call_id=call["id"], name=call["name"],
                                       status="success" if outcome.status == "OK" else "error"))
        return {"messages": results, "rounds": state.get("rounds", 0) + 1}

    def route(state: AgentState) -> str:
        last = state["messages"][-1]
        if isinstance(last, AIMessage) and last.tool_calls and state.get("rounds", 0) < run.max_tool_rounds:
            return "tools"
        return END

    graph = StateGraph(AgentState)
    graph.add_node("agent", agent)
    graph.add_node("tools", tools)
    graph.add_edge(START, "agent")
    graph.add_conditional_edges("agent", route, {"tools": "tools", END: END})
    graph.add_edge("tools", "agent")
    return graph.compile()


def final_text(message: AnyMessage | None) -> str:
    if message is None:
        return ""
    return (message.text or "").strip()


def run_agent(run: AgentRun, history: list[AnyMessage]) -> Iterator[dict[str, Any]]:
    """Streams {"event": token | thinking | tool_start | tool_end} dicts, then one {"event": "final"}."""
    graph = build_graph(run)
    state: dict[str, Any] | None = None
    for mode, chunk in graph.stream({"messages": history, "rounds": 0}, stream_mode=["custom", "values"],
                                    config={"recursion_limit": 2 * run.max_tool_rounds + 6}):
        if mode == "custom":
            yield chunk
        else:
            state = chunk
    messages = (state or {}).get("messages", [])
    last = messages[-1] if messages else None
    stop_reason = (getattr(last, "response_metadata", {}) or {}).get("stop_reason") if last is not None else None
    budget_hit = isinstance(last, AIMessage) and bool(last.tool_calls)
    text = final_text(last) if isinstance(last, AIMessage) else ""
    if budget_hit:
        text = (text + "\n\n" if text else "") + ("_I could not finish this within the allowed number of lookups. "
                                                  "Try a narrower question._")
    if not text:
        text = "_No answer was produced._"
    yield {"event": "final", "text": text, "stop_reason": stop_reason, "budget_hit": budget_hit,
           "rounds": (state or {}).get("rounds", 0)}


def default_model_factory(cfg) -> Any:
    from langchain_anthropic import ChatAnthropic

    kwargs: dict[str, Any] = dict(model=cfg.ANTHROPIC_MODEL, api_key=cfg.ANTHROPIC_API_KEY, max_tokens=cfg.ANTHROPIC_MAX_TOKENS,
                                  timeout=cfg.ANTHROPIC_TIMEOUT, max_retries=cfg.ANTHROPIC_MAX_RETRIES, stream_usage=True)
    if cfg.ANTHROPIC_BASE_URL:
        kwargs["base_url"] = cfg.ANTHROPIC_BASE_URL
    if cfg.ANTHROPIC_TEMPERATURE is not None:
        kwargs["temperature"] = cfg.ANTHROPIC_TEMPERATURE
    return ChatAnthropic(**kwargs)


ModelFactory = Callable[[Any], Any]
