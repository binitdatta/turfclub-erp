"""The graph every AI employee runs on (one LangGraph thread per run, checkpointed in MySQL):

    START -> prepare --(nothing to do)--------------------------------------------------------> report -> END
                |
                v
              agent <-> tools          Claude investigates with the employee's READ tools, then calls submit_proposal
                |  (no tool call: one nudge, then plan without a proposal)
                v
              plan                     deterministic policy: AUTO / APPROVAL / SKIP for every proposed action
                v
              execute_auto             AUTO actions -> the ERP, as the employee's service account
                v
              request_approvals --(none)-------------------------------------------------------> report
                v
              await_approval  <-----+  interrupt(): the thread is saved in MySQL and the run is paused - minutes or
                v                   |  days - until a person decides in the inbox (or the approval expires)
              apply_decisions ------+  approved -> ERP (with the approver's edits); rejected / expired -> recorded
                v   (all decided)
              report -> END

The model only ever sees read tools plus submit_proposal. Nothing it says reaches the ERP except through plan() (code)
and execute() (code), and anything the policy reserves for a person waits at await_approval.
"""
from __future__ import annotations

import json
import logging
import time
from dataclasses import dataclass
from datetime import date
from typing import Annotated, Any, TypedDict

from langchain_core.messages import AIMessage, AnyMessage, HumanMessage, SystemMessage, ToolMessage, message_chunk_to_message
from langgraph.graph import END, START, StateGraph
from langgraph.graph.message import add_messages
from langgraph.types import interrupt

from ..db import to_json
from ..employees.base import APPROVAL, AUTO, SKIP, ActionResult, Employee, ExecContext, Facts, PlannedAction
from ..platform.tools import ToolContext, ToolSpec
from .executor import run_tool
from .store import Store, utcnow
from .usage import Usage

log = logging.getLogger(__name__)

EPHEMERAL = {"type": "ephemeral"}
PROPOSAL_TOOL = "submit_proposal"

WORKFORCE_RULES = """

## How you work (all AI employees of the Rollingstone Turf Club)
- You are a digital employee with your own Keycloak service account. Every lookup you make is recorded, and every
  change to the ERP is made by the workforce engine after its policy - and, where required, a person - approves it.
- Use only your tools. Never guess figures: every number you use must come from the worklist or a tool result.
- Be efficient: a handful of well-chosen lookups, not every lookup for every row.
- Finish by calling submit_proposal exactly once. Its text is read by the person who approves your work, so write it
  for them: concrete, short, no markdown.
"""
BUDGET_NOTE = "You have used every lookup allowed for this run. Call submit_proposal now with what you have."
NUDGE = "You answered in text. Call submit_proposal now with your proposal - the text answer is not used."


class RunState(TypedDict, total=False):
    messages: Annotated[list[AnyMessage], add_messages]
    rounds: int
    facts: dict
    proposal: dict | None
    actions: list[dict]
    nudged: bool
    outcome: str


@dataclass
class RunContext:
    run_id: int
    employee: Employee
    cfg: Any
    store: Store
    model: Any
    tool_ctx: ToolContext
    exec_ctx: ExecContext
    trigger: str
    today: date


def proposal_spec(employee: Employee) -> dict[str, Any]:
    return {"name": PROPOSAL_TOOL,
            "description": "Submit your finished proposal for this run. Call it exactly once, at the end. The workforce "
                           "policy checks it and carries it out, or sends it to a person for approval.",
            "input_schema": employee.proposal_schema}


def anthropic_tools(tools: list[ToolSpec], employee: Employee, cache: bool) -> list[dict[str, Any]]:
    schemas = [t.anthropic_schema() for t in sorted(tools, key=lambda t: t.name)] + [proposal_spec(employee)]
    if cache:
        schemas[-1] = {**schemas[-1], "cache_control": EPHEMERAL}
    return schemas


def system_message(rc: RunContext, budget_spent: bool) -> SystemMessage:
    stable = {"type": "text", "text": rc.employee.prompt.strip() + WORKFORCE_RULES}
    if rc.cfg.ANTHROPIC_PROMPT_CACHE:
        stable["cache_control"] = EPHEMERAL
    tail = (f"Today is {rc.today.isoformat()} ({rc.cfg.CLUB_TIMEZONE}). This is run #{rc.run_id} of "
            f"{rc.employee.name}, the {rc.employee.title}, started by {rc.trigger}.")
    if budget_spent:
        tail += "\n\n" + BUDGET_NOTE
    return SystemMessage(content=[stable, {"type": "text", "text": tail}])


def plain(value: Any) -> Any:
    """JSON round trip: Decimals and dates become plain JSON so the checkpoint and the audit hold the same values."""
    return json.loads(to_json(value))


def build_graph(rc: RunContext) -> StateGraph:
    e, store, cfg = rc.employee, rc.store, rc.cfg
    allowed = {t.name: t for t in e.toolbox.list()}
    schemas = anthropic_tools(e.toolbox.list(), e, cfg.ANTHROPIC_PROMPT_CACHE)
    bound = rc.model.bind_tools(schemas)
    forced = rc.model.bind_tools(schemas, tool_choice=PROPOSAL_TOOL)

    # ------------------------------------------------------------------ prepare
    def prepare(state: RunState) -> dict[str, Any]:
        if state.get("facts"):
            facts = Facts.from_dict(state["facts"])        # computed by the watch trigger that started this run
        else:
            facts = e.prepare(rc.tool_ctx)
        data = plain(facts.to_dict())
        store.set_run(rc.run_id, facts_json=to_json(data))
        if facts.fingerprint is not None:   # the watch only starts a new run when the worklist changes from this one
            store.set_fingerprint(e.code, facts.fingerprint)
        store.step(rc.run_id, "prepare", facts.headline or "Worklist prepared")
        if facts.empty:
            return {"facts": data, "outcome": "NOTHING_TO_DO", "rounds": 0}
        task = (f"WORKLIST for {rc.today.isoformat()} (JSON):\n{json.dumps(data['data'], ensure_ascii=False)}\n\n"
                f"Investigate what you need with your tools, then call {PROPOSAL_TOOL}.")
        return {"facts": data, "messages": [HumanMessage(content=task)], "rounds": 0, "nudged": False}

    # ------------------------------------------------------------------ agent / tools loop
    def agent(state: RunState) -> dict[str, Any]:
        rounds = state.get("rounds", 0)
        budget_spent = rounds >= cfg.MAX_TOOL_ROUNDS
        model = forced if (budget_spent or state.get("nudged")) else bound
        messages = [system_message(rc, budget_spent), *state["messages"]]
        started = time.monotonic()
        merged = None
        for chunk in model.stream(messages):
            merged = chunk if merged is None else merged + chunk
        if merged is None:
            raise RuntimeError("The model returned an empty stream")
        message = message_chunk_to_message(merged)
        usage = Usage.from_message(message)
        meta = getattr(message, "response_metadata", {}) or {}
        store.usage(rc.run_id, e.code, cfg.ANTHROPIC_MODEL, rounds + 1, usage, usage.cost(cfg), meta.get("stop_reason"),
                    message.id, int((time.monotonic() - started) * 1000))
        names = [c["name"] for c in message.tool_calls]
        store.step(rc.run_id, "agent", f"Claude round {rounds + 1}: " + (", ".join(names) if names else "answered in text"),
                   (message.text or "").strip()[:2000] or None)
        return {"messages": [message]}

    def route_agent(state: RunState) -> str:
        last = state["messages"][-1]
        if isinstance(last, AIMessage) and last.tool_calls:
            return "tools"
        return "plan" if state.get("nudged") else "nudge"

    def nudge(state: RunState) -> dict[str, Any]:
        return {"messages": [HumanMessage(content=NUDGE)], "nudged": True}

    def tools(state: RunState) -> dict[str, Any]:
        last = state["messages"][-1]
        rounds = state.get("rounds", 0) + 1
        results, proposal = [], state.get("proposal")
        for call in last.tool_calls:
            if call["name"] == PROPOSAL_TOOL:
                proposal = plain(call.get("args") or {})
                results.append(ToolMessage(content="Proposal received. Thank you - the workforce policy takes it from here.",
                                           tool_call_id=call["id"], name=PROPOSAL_TOOL))
                continue
            outcome = run_tool(call, allowed, rc.tool_ctx)
            store.tool_call(rc.run_id, rounds, outcome)
            results.append(ToolMessage(content=outcome.model_text, tool_call_id=call["id"], name=call["name"],
                                       status="success" if outcome.status == "OK" else "error"))
        store.set_run(rc.run_id, rounds=rounds)
        return {"messages": results, "rounds": rounds, "proposal": proposal}

    def route_tools(state: RunState) -> str:
        return "plan" if state.get("proposal") is not None else "agent"

    # ------------------------------------------------------------------ deterministic policy and execution
    def plan(state: RunState) -> dict[str, Any]:
        facts = Facts.from_dict(state["facts"])
        proposal = state.get("proposal")
        actions = e.plan(rc.tool_ctx, facts, proposal)
        store.set_run(rc.run_id, proposal_json=to_json(proposal) if proposal is not None else None)
        counts = {m: sum(1 for a in actions if a.mode == m) for m in (AUTO, APPROVAL, SKIP)}
        store.step(rc.run_id, "plan", f"Policy: {counts[AUTO]} automatic, {counts[APPROVAL]} for approval, {counts[SKIP]} skipped",
                   "\n".join(f"[{a.mode}] {a.title}" + (f" - {'; '.join(a.reasons)}" if a.reasons else "") for a in actions)
                   or ("No proposal from the AI." if proposal is None else None))
        return {"actions": plain([a.to_dict() for a in actions])}

    def carry_out(action: PlannedAction, mode: str, approval_id: int | None, approved_by: str | None) -> None:
        existing = store.action(rc.run_id, action.key)
        if existing is not None:
            if existing["status"] == "EXECUTING":   # the process stopped during the ERP call: never repeat it blindly
                store.finish_action(existing["id"], "FAILED", None, None,
                                    "The process stopped during the ERP call - check the ERP before doing this by hand.")
            return
        action_id = store.begin_action(rc.run_id, action.key, approval_id, e.code, e.client_id, action.kind, mode, action.title,
                                       action.payload, action.amount)
        if action_id is None:
            return
        rc.exec_ctx.approved_by = approved_by
        try:
            result = e.execute(rc.exec_ctx, action)
        except Exception as ex:  # noqa: BLE001 - a failed action is recorded, the run goes on
            log.exception("Action %s of run %s failed", action.key, rc.run_id)
            result = ActionResult("FAILED", error=f"{ex.__class__.__name__}: {ex}"[:1000])
        store.finish_action(action_id, result.status, result.erp_reference, result.response, result.error)
        if result.status == "DONE" and result.document:
            store.document(rc.run_id, action_id, e.code, result.document)
        store.step(rc.run_id, "execute", f"{'Done' if result.status == 'DONE' else 'FAILED'}: {action.title}",
                   result.erp_reference if result.status == "DONE" else result.error)

    def record_not_done(action: PlannedAction, mode: str, approval_id: int | None, why: str) -> None:
        if store.action(rc.run_id, action.key) is None:
            aid = store.begin_action(rc.run_id, action.key, approval_id, e.code, e.client_id, action.kind, mode, action.title,
                                     action.payload, action.amount, status="SKIPPED")
            if aid is not None:
                store.step(rc.run_id, "execute", f"{mode.title()}: {action.title}", why)

    def execute_auto(state: RunState) -> dict[str, Any]:
        for d in state.get("actions") or []:
            a = PlannedAction.from_dict(d)
            if a.mode == AUTO:
                carry_out(a, "AUTO", None, None)
            elif a.mode == SKIP:
                record_not_done(a, "SKIPPED", None, "; ".join(a.reasons) or a.summary)
        return {}

    def refresh_fingerprint() -> None:
        """After acting (or asking), remember the worklist as it is NOW - items the AI deliberately left out stay on it,
        and the watch must not start a new run for them every few minutes."""
        if not e.watch_interval(cfg):
            return
        try:
            store.set_fingerprint(e.code, e.prepare(rc.tool_ctx).fingerprint or "")
        except Exception:  # noqa: BLE001 - only an optimisation of the watch
            log.warning("Could not refresh the watch fingerprint of %s", e.code, exc_info=True)

    def request_approvals(state: RunState) -> dict[str, Any]:
        created = 0
        for d in state.get("actions") or []:
            a = PlannedAction.from_dict(d)
            if a.mode == APPROVAL:
                store.create_approval(rc.run_id, e.code, a, e.approver_role, e.escalate_minutes(cfg), e.expire_hours(cfg))
                created += 1
        pending = store.pending_of_run(rc.run_id)
        if pending:
            store.set_run(rc.run_id, status="WAITING_APPROVAL")
            store.step(rc.run_id, "approval", f"Waiting for {pending} approval(s) by a {e.approver_label}",
                       f"The run is paused (checkpointed in MySQL) until each is approved, rejected or expires after "
                       f"{e.expire_hours(cfg)} hours. Escalation to TC_ADMIN after {e.escalate_minutes(cfg)} minutes.")
            refresh_fingerprint()
        return {}

    def route_pending(state: RunState) -> str:
        return "await_approval" if store.pending_of_run(rc.run_id) else "report"

    def await_approval(state: RunState) -> dict[str, Any]:
        interrupt({"run_id": rc.run_id, "pending": store.pending_of_run(rc.run_id)})
        return {}

    def apply_decisions(state: RunState) -> dict[str, Any]:
        store.set_run(rc.run_id, status="RUNNING")
        planned = {d["key"]: PlannedAction.from_dict(d) for d in state.get("actions") or []}
        for ap in store.approvals_of_run(rc.run_id):
            if ap["status"] == "PENDING" or store.action(rc.run_id, ap["action_key"]) is not None:
                continue
            a = planned.get(ap["action_key"])
            if a is None:
                continue
            if ap["status"] == "APPROVED":
                edited = ap.get("edited_payload")
                if edited:
                    a.payload = edited if isinstance(edited, dict) else json.loads(edited)
                    a.amount = a.payload.get("estimatedTotal", a.amount)
                carry_out(a, "APPROVED", ap["id"], ap.get("decided_name") or ap.get("decided_by"))
            else:
                who = ap.get("decided_name") or ap.get("decided_by") or "system"
                record_not_done(a, ap["status"], ap["id"],
                                f"{ap['status'].title()} by {who}" + (f": {ap['decision_comment']}" if ap.get("decision_comment") else ""))
        if store.pending_of_run(rc.run_id):
            store.set_run(rc.run_id, status="WAITING_APPROVAL")
        return {}

    # ------------------------------------------------------------------ report
    def report(state: RunState) -> dict[str, Any]:
        facts = Facts.from_dict(state.get("facts"))
        if state.get("outcome") == "NOTHING_TO_DO" or facts.empty:
            store.set_run(rc.run_id, status="NOTHING_TO_DO", summary=facts.headline, finished_at=utcnow())
            store.step(rc.run_id, "report", "Nothing to do")
            return {"outcome": "NOTHING_TO_DO"}
        rows = store.db.query("SELECT mode, status, title, error FROM action WHERE run_id = %s ORDER BY id", (rc.run_id,))
        done = sum(1 for r in rows if r["status"] == "DONE")
        failed = [r for r in rows if r["status"] == "FAILED"]
        not_done = sum(1 for r in rows if r["status"] == "SKIPPED")
        proposal = state.get("proposal") or {}
        text = (proposal.get("summary") or facts.headline or "").strip()
        tally = f"{done} action(s) done, {not_done} not carried out (skipped, rejected or expired), {len(failed)} failed."
        store.set_run(rc.run_id, status="COMPLETED", summary=f"{text}\n\n{tally}".strip(), finished_at=utcnow(),
                      error="; ".join(f"{r['title']}: {r['error']}" for r in failed)[:1000] or None)
        store.step(rc.run_id, "report", "Run finished", tally)
        refresh_fingerprint()
        return {"outcome": "COMPLETED"}

    g = StateGraph(RunState)
    for name, fn in (("prepare", prepare), ("agent", agent), ("nudge", nudge), ("tools", tools), ("plan", plan),
                     ("execute_auto", execute_auto), ("request_approvals", request_approvals),
                     ("await_approval", await_approval), ("apply_decisions", apply_decisions), ("report", report)):
        g.add_node(name, fn)
    g.add_edge(START, "prepare")
    g.add_conditional_edges("prepare", lambda s: "report" if s.get("outcome") == "NOTHING_TO_DO" else "agent",
                            {"report": "report", "agent": "agent"})
    g.add_conditional_edges("agent", route_agent, {"tools": "tools", "nudge": "nudge", "plan": "plan"})
    g.add_edge("nudge", "agent")
    g.add_conditional_edges("tools", route_tools, {"plan": "plan", "agent": "agent"})
    g.add_edge("plan", "execute_auto")
    g.add_edge("execute_auto", "request_approvals")
    g.add_conditional_edges("request_approvals", route_pending, {"await_approval": "await_approval", "report": "report"})
    g.add_edge("await_approval", "apply_decisions")
    g.add_conditional_edges("apply_decisions", route_pending, {"await_approval": "await_approval", "report": "report"})
    g.add_edge("report", END)
    return g
