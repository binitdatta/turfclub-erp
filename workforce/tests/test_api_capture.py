"""The wire capture: every HTTP exchange with the Claude Messages API is stored in api_exchange exactly as it travelled
(API key redacted), and the API calls pages show it call by call."""
from __future__ import annotations

import json

import pymysql
import pytest

from .conftest import login
from .fake_anthropic import error_reply, tool_reply
from .test_engine import SMALL


def engine_of(app):
    return app.extensions["workforce.engine"]


def exchanges(db, run_id):
    return db.query("SELECT * FROM api_exchange WHERE run_id = %s ORDER BY id", (run_id,))


def test_every_call_is_captured_byte_for_byte(engine, fake_llm, erp):
    fake_llm.script = [tool_reply("upcoming_race_meetings", {"days": 14}, "tu_1", preamble="Checking racedays."),
                       tool_reply("submit_proposal", SMALL, "tu_2")]
    run_id = engine.start("replenisher", "MANUAL", "buyer")
    assert engine.store.run(run_id)["status"] == "COMPLETED"
    rows = exchanges(engine.db, run_id)
    assert [(x["round_no"], x["attempt"], x["status_code"]) for x in rows] == [(1, 1, 200), (2, 1, 200)]
    first = rows[0]
    assert first["employee_code"] == "replenisher"
    assert first["method"] == "POST" and first["url"].endswith("/v1/messages")
    headers = {k.lower(): v for k, v in json.loads(first["request_headers"]).items()}
    assert headers["x-api-key"] == "****"                            # never the real key
    assert "sk-ant-test" not in first["request_body"] and "sk-ant-test" not in first["request_headers"]
    assert headers["anthropic-version"]
    # the stored body is exactly what the server received
    assert json.loads(first["request_body"]) == fake_llm.requests[0]["body"]
    assert first["request_bytes"] == len(first["request_body"].encode())
    body = json.loads(first["request_body"])
    assert body["model"] == "claude-test-model" and body["stream"] is True
    assert body["tools"][-1]["name"] == "submit_proposal"
    # the response is the raw SSE stream, with Anthropic's request id
    assert first["response_body"].startswith("event: message_start")
    assert "event: message_stop" in first["response_body"]
    assert first["request_id"] == "req_fake_1" and rows[1]["request_id"] == "req_fake_2"
    resp_headers = {k.lower(): v for k, v in json.loads(first["response_headers"]).items()}
    assert resp_headers["content-type"] == "text/event-stream"
    assert first["duration_ms"] is not None and first["error"] is None
    # the second call carries the whole conversation again: the tool call and its result
    second = json.loads(rows[1]["request_body"])
    assert len(second["messages"]) == 3 and second["messages"][1]["role"] == "assistant"


def test_a_failed_call_is_captured_too(engine, fake_llm, erp):
    fake_llm.script = [error_reply(401, "authentication_error", "invalid x-api-key")]
    run_id = engine.start("replenisher", "MANUAL", "buyer")
    assert engine.store.run(run_id)["status"] == "FAILED"
    rows = exchanges(engine.db, run_id)
    assert len(rows) == 1 and rows[0]["status_code"] == 401
    assert "authentication_error" in rows[0]["response_body"]


def test_capture_can_be_switched_off(engine, fake_llm, erp):
    engine.capture_ready = False
    fake_llm.script = [tool_reply("submit_proposal", SMALL, "tu_1")]
    run_id = engine.start("replenisher", "MANUAL", "buyer")
    assert engine.store.run(run_id)["status"] == "COMPLETED"
    assert exchanges(engine.db, run_id) == []
    assert len(fake_llm.requests) == 1                                # the call itself still happened


def test_the_capture_is_append_only(engine, fake_llm, erp):
    fake_llm.script = [tool_reply("submit_proposal", SMALL, "tu_1")]
    run_id = engine.start("replenisher", "MANUAL", "buyer")
    x = exchanges(engine.db, run_id)[0]
    with pytest.raises(pymysql.err.OperationalError):
        engine.db.update("UPDATE api_exchange SET response_body = 'x' WHERE id = %s", (x["id"],))
    with pytest.raises(pymysql.err.OperationalError):
        engine.db.update("DELETE FROM api_exchange WHERE id = %s", (x["id"],))


def test_api_call_pages(app, fake_llm, erp):
    fake_llm.script = [tool_reply("upcoming_race_meetings", {"days": 14}, "tu_1", preamble="Checking racedays."),
                       tool_reply("submit_proposal", SMALL, "tu_2")]
    run_id = engine_of(app).start("replenisher", "MANUAL", "buyer")
    ids = [x["id"] for x in exchanges(engine_of(app).db, run_id)]
    c = app.test_client()
    login(c, "buyer")
    listing = c.get("/api-calls")
    assert listing.status_code == 200
    html = listing.get_data(as_text=True)
    assert f"/api-calls/{ids[0]}" in html and f"/api-calls/{ids[1]}" in html
    assert f"/api-calls/{ids[0]}" in c.get(f"/api-calls?run={run_id}").get_data(as_text=True)
    run = c.get(f"/runs/{run_id}").get_data(as_text=True)
    assert f"/api-calls/{ids[0]}" in run and "HTTP exchange" in run
    page = c.get(f"/api-calls/{ids[1]}")
    assert page.status_code == 200
    text = page.get_data(as_text=True)
    for part in ("The HTTP request", "Anatomy of the request body", "submit_proposal", "message_start",
                 "The message the SDK assembled", "req_fake_2", "Previous call", "new since the previous call"):
        assert part in text, part
    assert "sk-ant-test" not in text
    dl = c.get(f"/api-calls/{ids[0]}.json")
    assert dl.status_code == 200
    doc = json.loads(dl.data)
    assert doc["request"]["body"]["model"] == "claude-test-model" if isinstance(doc["request"]["body"], dict) \
        else "claude-test-model" in doc["request"]["body"]
    curl = c.get(f"/api-calls/{ids[0]}.curl").get_data(as_text=True)
    assert "\ncurl " in curl and "$ANTHROPIC_API_KEY" in curl and "sk-ant-test" not in curl
    assert c.get("/api-calls/999999").status_code == 404
    login(c, "accountant")                                 # collections only: no replenisher calls
    assert c.get(f"/api-calls/{ids[0]}").status_code == 403
    assert f"/api-calls/{ids[0]}" not in c.get("/api-calls").get_data(as_text=True)
    tote = app.test_client()
    login(tote, "tote")                                    # wagering has no AI employee
    assert tote.get("/api-calls").status_code == 403


@pytest.mark.parametrize("encoding", ["gzip", "br"])
def test_a_compressed_response_is_stored_decoded(engine, fake_llm, erp, encoding):
    if encoding == "br":
        pytest.importorskip("brotli")
    fake_llm.encoding = encoding
    fake_llm.script = [tool_reply("submit_proposal", SMALL, "tu_1")]
    run_id = engine.start("replenisher", "MANUAL", "buyer")
    assert engine.store.run(run_id)["status"] == "COMPLETED"
    x = exchanges(engine.db, run_id)[0]
    assert json.loads(x["response_headers"])["Content-Encoding"] == encoding     # stored as it travelled
    assert x["response_body"].startswith("event: message_start")                 # but the body is readable
    assert "event: message_stop" in x["response_body"]
    assert x["request_id"] == "req_fake_1"                                       # Request-Id found case-insensitively


def test_header_lookups_ignore_case():
    from workforce.platform.capture import Headers, _headers, decode_body
    h = _headers([(b"Content-Type", b"text/event-stream"), (b"X-Api-Key", b"sk-ant-api03-abcdefghijklmnop")])
    assert h.get("content-type") == "text/event-stream" and "CONTENT-TYPE" in h and h["Content-type"]
    assert "abcdefghijklmnop" not in h["x-api-key"]
    assert Headers({"Content-Encoding": "gzip"}).get("content-encoding") == "gzip"
    assert decode_body(b"plain", "identity") == b"plain"
    assert decode_body(b"not really compressed", "gzip") == b"not really compressed"   # broken: shown as it came
    assert decode_body(b"x", "unknown-encoding") == b"x"
