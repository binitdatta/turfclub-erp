"""The wire capture of the ERP and Keycloak calls: with the REAL ApiClient and token client talking HTTP to a fake ERP
and a fake Keycloak, every call of a run is stored in http_exchange - tagged with where in the run it happened - and the
pages show them, with the Claude calls, as one timeline."""
from __future__ import annotations

import json

import pymysql
import pytest

from .conftest import login
from .fake_anthropic import tool_reply
from .fake_http_erp import FakeHttpErp
from .test_engine import SMALL


@pytest.fixture()
def http_erp(monkeypatch, test_config):
    with FakeHttpErp() as fake:
        for key, value in fake.env().items():
            monkeypatch.setenv(key, value)
        monkeypatch.setattr(test_config, "KEYCLOAK_ISSUER", f"{fake.url}/realms/turfclub")
        yield fake


@pytest.fixture()
def wire_engine(test_config, clean_db, http_erp, model_factory):
    from workforce.db import Database
    from workforce.employees import load_roster
    from workforce.engine.runner import Engine
    from workforce.platform import Platform

    eng = Engine(test_config, Database(test_config), Platform(test_config), load_roster(), model_factory=model_factory)
    eng.setup()
    yield eng
    eng.shutdown()


def calls(db, run_id):
    return db.query("SELECT * FROM http_exchange WHERE run_id = %s ORDER BY started_at, id", (run_id,))


def run_rex(engine, fake_llm):
    fake_llm.script = [tool_reply("upcoming_race_meetings", {"days": 14}, "tu_1", preamble="Checking racedays."),
                       tool_reply("submit_proposal", SMALL, "tu_2")]
    run_id = engine.start("replenisher", "MANUAL", "buyer")
    assert engine.store.run(run_id)["status"] in ("COMPLETED", "WAITING_APPROVAL")
    return run_id


def test_every_erp_and_keycloak_call_of_a_run_is_captured(wire_engine, fake_llm, http_erp):
    run_id = run_rex(wire_engine, fake_llm)
    rows = calls(wire_engine.db, run_id)
    targets = [r["target"] for r in rows]
    assert targets[:2] == ["KEYCLOAK", "KEYCLOAK"]                        # discovery, then the token - before any ERP call
    assert rows[0]["url"].endswith("/.well-known/openid-configuration")
    token = rows[1]
    assert token["method"] == "POST" and token["url"].endswith("/protocol/openid-connect/token")
    assert token["request_body"] == "grant_type=client_credentials"
    assert "Basic " in json.loads(token["request_headers"])["Authorization"]
    assert "(redacted" in json.loads(token["request_headers"])["Authorization"] or "****" in token["request_headers"]
    body = json.loads(token["response_body"])
    assert body["access_token"].endswith(")") and "redacted" in body["access_token"]   # the token itself is never stored
    claims = json.loads(token["auth_claims"])
    assert claims["payload"]["azp"] == "ai-replenisher"
    assert "SVC_REQUISITION_CREATE" in claims["payload"]["realm_access"]["roles"]

    erp = [r for r in rows if r["target"] == "ERP"]
    assert erp, "no ERP calls captured"
    # prepare: the worklist is built by code, before Claude is asked anything
    prep = [r for r in erp if r["phase"] == "prepare"]
    assert prep and all(r["method"] == "GET" for r in prep)
    assert any("/m/INVENTORY/api/v1/" in r["url"] for r in prep)
    # the read tool Claude asked for in round 1, tagged with its tool_use id
    tool = [r for r in erp if r["tool_use_id"] == "tu_1"]
    assert tool and tool[0]["tool_name"] == "upcoming_race_meetings" and tool[0]["phase"] == "tools"
    assert "/m/RACING/api/v1/meetings?" in tool[0]["url"] and "from=" in tool[0]["url"]
    assert tool[0]["status_code"] == 200 and tool[0]["response_body"]
    hdr = json.loads(tool[0]["request_headers"])
    assert hdr["Authorization"].startswith("Bearer ") and "redacted" in hdr["Authorization"]
    assert json.loads(tool[0]["auth_claims"])["payload"]["preferred_username"] == "service-account-ai-replenisher"
    assert tool[0]["request_id"] == f"ai-replenisher-run{run_id}"
    # the ERP write the executor made for the AUTO requisition
    writes = [r for r in erp if r["method"] == "POST"]
    assert writes and writes[0]["action_key"] and writes[0]["phase"] in ("execute_auto", "apply_decisions")
    assert "/m/PROCUREMENT/api/v1/requisitions" in writes[0]["url"] and writes[0]["status_code"] == 201
    assert json.loads(writes[0]["request_body"])["lines"]
    # nothing secret anywhere
    dump = json.dumps([{k: str(v) for k, v in r.items()} for r in rows])
    assert "c2lnbmF0dXJl" not in dump and "ai-replenisher-secret" not in dump
    assert http_erp.token_requests == 1                                  # the token is cached for the whole run


def test_a_refused_erp_call_is_captured_with_its_answer(wire_engine, fake_llm, http_erp):
    http_erp.erp.down.add("RACING")                                       # the racing service answers 503
    run_id = run_rex(wire_engine, fake_llm)
    tool = [r for r in calls(wire_engine.db, run_id) if r["tool_use_id"] == "tu_1"][0]
    assert tool["status_code"] == 503 and "not running" in tool["response_body"]


def test_erp_capture_can_be_switched_off(wire_engine, fake_llm, http_erp):
    wire_engine.wire_ready = False
    run_id = run_rex(wire_engine, fake_llm)
    assert calls(wire_engine.db, run_id) == []
    assert http_erp.erp.calls                                             # the calls themselves still happened


def test_the_erp_capture_is_append_only(wire_engine, fake_llm, http_erp):
    run_id = run_rex(wire_engine, fake_llm)
    row = calls(wire_engine.db, run_id)[0]
    with pytest.raises(pymysql.err.OperationalError):
        wire_engine.db.update("UPDATE http_exchange SET response_body = 'x' WHERE id = %s", (row["id"],))
    with pytest.raises(pymysql.err.OperationalError):
        wire_engine.db.update("DELETE FROM http_exchange WHERE id = %s", (row["id"],))


def test_watch_calls_are_stored_on_the_run_they_start(wire_engine, fake_llm, http_erp):
    from workforce.engine.scheduler import WorkforceScheduler
    sched = WorkforceScheduler(wire_engine)
    sched.leader = True
    fake_llm.script = [tool_reply("submit_proposal", SMALL, "tu_1")]
    sched.watch("replenisher")
    run_id = wire_engine.db.scalar("SELECT MAX(id) FROM run WHERE employee_code = 'replenisher'")
    rows = calls(wire_engine.db, run_id)
    assert [r for r in rows if r["phase"] == "watch" and r["target"] == "ERP"]
    assert not [r for r in rows if r["phase"] == "prepare"]              # the watch's worklist was reused, not re-read


def test_outside_a_run_nothing_is_recorded(wire_engine, http_erp):
    e = wire_engine.roster["replenisher"]
    e.prepare(wire_engine.tool_context(e, None))                          # e.g. the employees page computing a preview
    assert wire_engine.db.query("SELECT id FROM http_exchange") == []


def test_wire_pages(test_config, clean_db, http_erp, model_factory, fake_llm):
    from workforce import create_app
    from workforce.platform import Platform

    app = create_app(test_config, TESTING=True, START_SCHEDULER=False, platform=Platform(test_config),
                     model_factory=model_factory)
    eng = app.extensions["workforce.engine"]
    run_id = run_rex(eng, fake_llm)
    rows = calls(eng.db, run_id)
    tool = [r for r in rows if r["tool_use_id"] == "tu_1"][0]
    token = [r for r in rows if r["target"] == "KEYCLOAK" and r["method"] == "POST"][0]
    c = app.test_client()
    login(c, "buyer")
    run = c.get(f"/runs/{run_id}").get_data(as_text=True)
    assert "Everything on the wire" in run and f"/http-calls/{tool['id']}" in run and "/api-calls/" in run
    listing = c.get(f"/api-calls?run={run_id}").get_data(as_text=True)
    assert f"/http-calls/{tool['id']}" in listing and "Keycloak" in listing
    assert f"/http-calls/{tool['id']}" not in c.get(f"/api-calls?run={run_id}&kind=CLAUDE").get_data(as_text=True)
    for kind in ("ERP", "KEYCLOAK", "CLAUDE", ""):                       # every filter on its own
        assert c.get(f"/api-calls?employee=&kind={kind}").status_code == 200, kind
    assert f"/http-calls/{tool['id']}" in c.get("/api-calls?kind=ERP").get_data(as_text=True)
    assert f"/http-calls/{token['id']}" in c.get("/api-calls?kind=KEYCLOAK").get_data(as_text=True)
    page = c.get(f"/http-calls/{tool['id']}")
    assert page.status_code == 200
    text = page.get_data(as_text=True)
    for part in ("GET", "/api/v1/meetings", "upcoming_race_meetings", "service-account-ai-replenisher", "SVC_READ",
                 "Query parameters", "The response body", "Claude asked for this"):
        assert part in text, part
    assert "c2lnbmF0dXJl" not in text
    tok = c.get(f"/http-calls/{token['id']}").get_data(as_text=True)
    assert "client_credentials" in tok and "SVC_REQUISITION_CREATE" in tok and "redacted" in tok
    dl = c.get(f"/http-calls/{tool['id']}.json")
    assert dl.status_code == 200 and json.loads(dl.data)["request"]["method"] == "GET"
    assert "curl" in c.get(f"/http-calls/{tool['id']}.curl").get_data(as_text=True)
    assert c.get("/http-calls/999999").status_code == 404
    login(c, "accountant")
    assert c.get(f"/http-calls/{tool['id']}").status_code == 403
