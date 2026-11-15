from datetime import date

import pytest

from turfbot.agent.executor import run_tool, shape_for_model
from turfbot.agent.graph import anthropic_tools
from turfbot.agent.tools import REGISTRY, ToolContext, tools_for
from turfbot.auth.session import User
from turfbot.config import MODULES, Config

from .conftest import ROLES
from .fakes import FakeApi


def ctx_for(username, api=None):
    user = User(username, username.title(), None, frozenset(ROLES[username]))
    return ToolContext(api=api or FakeApi(), cfg=Config(), user=user, today=date(2026, 10, 24))


def test_every_tool_has_a_known_module_and_valid_schema():
    assert len(REGISTRY) >= 50
    for spec in REGISTRY.values():
        assert spec.module in MODULES, spec.name
        schema = spec.anthropic_schema()
        assert schema["input_schema"]["type"] == "object"
        assert set(spec.required) <= set(spec.properties), spec.name
        assert 1 <= len(schema["name"]) <= 64 and schema["name"].replace("_", "").isalnum()


def test_accountant_gets_finance_tools_only():
    names = {t.name for t in tools_for(ROLES["accountant"])}
    assert {"outstanding_payables", "customer_balance", "trial_balance", "cash_position", "search_parties"} <= names
    assert not names & {"race_card", "items_below_reorder", "search_horses", "party_change_history", "audit_events"}


def test_audit_tools_need_auditor_or_admin():
    assert "party_change_history" in {t.name for t in tools_for(ROLES["auditor"])}
    assert "party_change_history" in {t.name for t in tools_for({"TC_ADMIN"})}
    assert "party_change_history" not in {t.name for t in tools_for({"CORE_MANAGE", "CORE_VIEW"})}


def test_tool_not_given_to_user_is_denied_even_if_model_asks():
    ctx = ctx_for("accountant")
    allowed = {t.name: t for t in tools_for(ctx.user.roles)}
    out = run_tool({"id": "t1", "name": "race_card", "args": {}}, allowed, ctx)
    assert out.status == "DENIED" and "Race Operations" in out.model_text
    assert ctx.api.calls == []


def test_outstanding_payables_filters_supplier_and_open_status():
    ctx = ctx_for("accountant")
    allowed = {t.name: t for t in tools_for(ctx.user.roles)}
    out = run_tool({"id": "t1", "name": "outstanding_payables", "args": {"supplier": "prairie feed"}}, allowed, ctx)
    assert out.status == "OK"
    import json
    data = json.loads(out.stored_json)
    assert [i["invoiceNumber"] for i in data["openInvoices"]] == ["PF-1001", "PF-1002"]
    assert data["totalOutstanding"] == {"USD": 1550.0}
    assert data["totalOverdue"] == {"USD": 1250.0}
    assert data["openInvoices"][0]["daysOverdue"] == 4
    assert data["draftsNotYetApproved"] == []


def test_party_history_resolves_name_and_returns_candidates_when_ambiguous():
    import json
    ctx = ctx_for("auditor")
    allowed = {t.name: t for t in tools_for(ctx.user.roles)}
    out = run_tool({"id": "t1", "name": "party_change_history",
                    "args": {"party": "Blue Ridge Bloodstock", "from_date": "2026-10-17", "to_date": "2026-10-24"}}, allowed, ctx)
    data = json.loads(out.stored_json)
    assert data["party"]["id"] == 7 and data["changes"][0]["actor"] == "coreadmin"
    assert ("CORE", "/parties/7/audit", {"from": "2026-10-17", "to": "2026-10-24"}) in ctx.api.calls
    out = run_tool({"id": "t2", "name": "party_change_history", "args": {"party": "Blue"}}, allowed, ctx)
    assert {c["id"] for c in json.loads(out.stored_json)["candidates"]} == {7, 11}


def test_bad_arguments_and_api_errors_go_back_to_the_model():
    ctx = ctx_for("auditor", FakeApi(fail_modules={"AP"}))
    allowed = {t.name: t for t in tools_for(ctx.user.roles)}
    out = run_tool({"id": "t1", "name": "audit_events", "args": {"from_date": "last week"}}, allowed, ctx)
    assert out.status == "ERROR" and "ISO date" in out.model_text
    out = run_tool({"id": "t2", "name": "ap_ageing", "args": {"bogus": 1}}, allowed, ctx)
    assert out.status == "ERROR" and "Unknown argument" in out.model_text
    out = run_tool({"id": "t3", "name": "ap_invoices", "args": {}}, allowed, ctx)
    assert out.status == "ERROR" and "not running" in out.model_text


def test_large_results_are_cut_for_the_model_but_kept_in_full():
    import json
    ctx = ctx_for("storekeeper")
    allowed = {t.name: t for t in tools_for(ctx.user.roles)}
    out = run_tool({"id": "t1", "name": "find_items", "args": {}}, allowed, ctx)
    assert out.status == "OK" and out.rows == 500 and out.truncated
    assert len(out.model_text) <= ctx.cfg.TOOL_RESULT_MAX_CHARS
    assert json.loads(out.model_text)["rowCount"] == 500
    assert len(json.loads(out.stored_json)) == 500


def test_shape_small_result_untouched():
    text, cut = shape_for_model([{"a": 1}], 100, 1000)
    assert text == '[{"a":1}]' and not cut


def test_cache_breakpoint_on_last_tool_only_and_stable_order():
    schemas = anthropic_tools(tools_for({"TC_ADMIN"}), cache=True)
    assert [s["name"] for s in schemas] == sorted(s["name"] for s in schemas)
    assert schemas[-1]["cache_control"] == {"type": "ephemeral"}
    assert all("cache_control" not in s for s in schemas[:-1])
    assert all("cache_control" not in s for s in anthropic_tools(tools_for({"TC_ADMIN"}), cache=False))


def test_race_card_on_a_day_without_racing_points_to_the_next_meeting():
    import json
    ctx = ctx_for("steward")
    allowed = {t.name: t for t in tools_for(ctx.user.roles)}
    out = run_tool({"id": "t1", "name": "race_card", "args": {"meeting_date": "2026-10-31"}}, allowed, ctx)
    data = json.loads(out.stored_json)
    assert data["found"] is False and data["nextMeetings"][0]["meetingDate"] == "2026-11-07"
    out = run_tool({"id": "t2", "name": "race_card", "args": {"meeting_date": "2026-11-07"}}, allowed, ctx)
    assert json.loads(out.stored_json)[0]["races"][0]["raceName"] == "Prairie Feed Maiden Plate"
