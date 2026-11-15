"""The LangGraph agent with the real ChatAnthropic client talking to a local fake Messages API."""
import json
from datetime import date

from langchain_anthropic import ChatAnthropic
from langchain_core.messages import HumanMessage

from turfbot.agent.graph import AgentRun, run_agent
from turfbot.agent.tools import ToolContext, tools_for
from turfbot.auth.session import User
from turfbot.config import Config

from .conftest import ROLES
from .fake_anthropic import FakeAnthropic, text_reply, tool_reply
from .fakes import FakeApi


class ListRecorder:
    def __init__(self):
        self.tools, self.usages = [], []

    def tool_call(self, outcome):
        self.tools.append(outcome)
        return len(self.tools)

    def usage(self, round_no, usage, stop_reason, request_id, latency_ms):
        self.usages.append((round_no, usage, stop_reason, request_id))


def make_run(fake, username="accountant", max_rounds=8):
    cfg = Config()
    user = User(username, username.title(), None, frozenset(ROLES[username]))
    model = ChatAnthropic(model="claude-test", api_key="sk-test", base_url=fake.url, max_tokens=256, max_retries=0, stream_usage=True)
    return AgentRun(model=model, tools=tools_for(user.roles), ctx=ToolContext(FakeApi(), cfg, user, date(2026, 10, 24)),
                    recorder=ListRecorder(), request_context="Today is Saturday 2026-10-24.", max_tool_rounds=max_rounds)


def test_tool_round_trip_streams_tokens_and_records_usage():
    with FakeAnthropic() as fake:
        fake.script = [
            tool_reply("outstanding_payables", {"supplier": "Prairie Feed"}, "toolu_01", preamble="Let me check.",
                       usage={"input_tokens": 120, "cache_creation_input_tokens": 3000, "output_tokens": 40}),
            text_reply("Prairie Feed is owed **1,550.00 USD** across 2 invoices.",
                       usage={"input_tokens": 300, "cache_read_input_tokens": 3000, "output_tokens": 25}),
        ]
        run = make_run(fake)
        events = list(run_agent(run, [HumanMessage(content="Outstanding payables for Prairie Feed")]))

    kinds = [e["event"] for e in events]
    assert kinds[0] == "token" and "tool_start" in kinds and "tool_end" in kinds and kinds[-1] == "final"
    final = events[-1]
    assert final["text"] == "Prairie Feed is owed **1,550.00 USD** across 2 invoices."
    assert final["stop_reason"] == "end_turn" and final["rounds"] == 1 and not final["budget_hit"]
    tool_end = next(e for e in events if e["event"] == "tool_end")
    assert tool_end["status"] == "OK" and tool_end["rows"] == 2

    rec = run.recorder
    assert rec.tools[0].arguments == {"supplier": "Prairie Feed"}
    (r1, u1, s1, id1), (r2, u2, s2, _) = rec.usages
    assert (r1, s1) == (1, "tool_use") and (r2, s2) == (2, "end_turn") and id1
    assert (u1.input_tokens, u1.cache_creation_tokens, u1.cache_read_tokens, u1.output_tokens) == (120, 3000, 0, 40)
    assert (u2.input_tokens, u2.cache_creation_tokens, u2.cache_read_tokens, u2.output_tokens) == (300, 0, 3000, 25)

    first, second = (r["body"] for r in fake.requests)
    # Messages API request shape: role-filtered tools with one cache breakpoint, cached system block, streaming
    assert first["stream"] is True and first["model"] == "claude-test"
    names = [t["name"] for t in first["tools"]]
    assert "outstanding_payables" in names and "race_card" not in names
    assert first["tools"][-1]["cache_control"] == {"type": "ephemeral"}
    assert first["system"][0]["cache_control"] == {"type": "ephemeral"} and "TurfBot" in first["system"][0]["text"]
    assert "2026-10-24" in first["system"][1]["text"] and "cache_control" not in first["system"][1]
    # the second call carries the assistant tool_use and our tool_result
    assistant = second["messages"][1]
    tool_use = next(b for b in assistant["content"] if b["type"] == "tool_use")
    assert tool_use == {"type": "tool_use", "id": "toolu_01", "name": "outstanding_payables", "input": {"supplier": "Prairie Feed"}}
    result = second["messages"][2]["content"][0]
    assert result["type"] == "tool_result" and result["tool_use_id"] == "toolu_01" and not result.get("is_error")
    content = result["content"] if isinstance(result["content"], str) else result["content"][0]["text"]
    assert json.loads(content)["totalOutstanding"] == {"USD": 1550.0}


def test_denied_tool_is_sent_back_as_error_result():
    with FakeAnthropic() as fake:
        fake.script = [tool_reply("race_card", {"meeting_date": "2026-10-24"}, "toolu_x"),
                       text_reply("Your roles do not include Race Operations.")]
        run = make_run(fake, "accountant")
        events = list(run_agent(run, [HumanMessage(content="Race card for Saturday")]))
    assert next(e for e in events if e["event"] == "tool_end")["status"] == "DENIED"
    result = fake.requests[1]["body"]["messages"][2]["content"][0]
    assert result["is_error"] is True
    assert run.ctx.api.calls == []


def test_tool_budget_stops_the_loop():
    with FakeAnthropic() as fake:
        fake.script = [tool_reply("cash_position", {}, "toolu_1"), tool_reply("cash_position", {}, "toolu_2"),
                       tool_reply("cash_position", {}, "toolu_3")]
        run = make_run(fake, "accountant", max_rounds=2)
        run.ctx.api = FakeApi(fail_modules={"TREASURY"})
        events = list(run_agent(run, [HumanMessage(content="cash?")]))
    final = events[-1]
    assert final["budget_hit"] and "allowed number of lookups" in final["text"]
    assert len(fake.requests) == 3
    assert "used every tool call" in fake.requests[2]["body"]["system"][1]["text"]
