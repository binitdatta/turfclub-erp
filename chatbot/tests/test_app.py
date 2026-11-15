"""Flask pages and the streaming chat API, with MySQL (schema chatbot_test), a fake ERP API and the fake Messages API."""
import io
import json

import pymysql
import pytest
from openpyxl import load_workbook

from .conftest import login
from .fake_anthropic import error_reply, text_reply, tool_reply


def sse_events(resp):
    events = []
    for block in resp.get_data(as_text=True).split("\n\n"):
        if not block.strip():
            continue
        lines = dict(line.split(": ", 1) for line in block.split("\n") if ": " in line)
        events.append((lines["event"], json.loads(lines["data"])))
    return events


def db_rows(cfg, sql, args=()):
    conn = pymysql.connect(host=cfg.MYSQL_HOST, port=cfg.MYSQL_PORT, user=cfg.MYSQL_USER, password=cfg.MYSQL_PASSWORD,
                           database=cfg.MYSQL_DATABASE, cursorclass=pymysql.cursors.DictCursor)
    with conn, conn.cursor() as cur:
        cur.execute(sql, args)
        return cur.fetchall()


def test_pages_require_sign_in(app):
    c = app.test_client()
    r = c.get("/chat")
    assert r.status_code == 302 and "/login" in r.headers["Location"] and "next=/chat" in r.headers["Location"]
    r = c.post("/api/chat", json={"message": "hi"})
    assert r.status_code == 401 and r.json["error"] == "unauthenticated"
    assert c.get("/health").json["status"] == "UP"


def test_chat_page_shows_only_the_users_modules(app):
    c = app.test_client()
    login(c, "accountant")
    html = c.get("/chat").get_data(as_text=True)
    assert "Outstanding payables for Prairie Feed" in html
    assert "Race card for Saturday" not in html and "Who changed" not in html
    assert ">AP<" in html and ">RACING<" not in html


def test_landing_page_is_public_and_describes_the_system(app):
    from turfbot.agent.tools import REGISTRY
    c = app.test_client()
    r = c.get("/")
    assert r.status_code == 200
    html = r.get_data(as_text=True)
    for text in ("Architecture", "Python dependencies", "langgraph", "wagering-service", "Accounts Receivable",
                 "Sign in to chat", 'href="/login?next=/chat"', 'id="architecture"'):
        assert text in html, text
    assert f">{len(REGISTRY)}<" in html                     # tool count from the registry
    assert html.count('class="tc-module h-100"') == 14       # one card per ERP module
    login(c, "accountant")
    assert "Open the chat" in c.get("/").get_data(as_text=True)


def test_full_chat_turn_is_streamed_and_audited(app, fake_llm, test_config):
    fake_llm.script = [
        tool_reply("outstanding_payables", {"supplier": "Prairie Feed"}, "toolu_A", preamble="Checking payables.",
                   usage={"input_tokens": 200, "cache_creation_input_tokens": 4000, "output_tokens": 30}),
        text_reply("**1,550.00 USD** is outstanding to Prairie Feed.", usage={"input_tokens": 500, "cache_read_input_tokens": 4000,
                                                                               "output_tokens": 20}),
    ]
    c = app.test_client()
    login(c, "accountant")
    r = c.post("/api/chat", json={"message": "Outstanding payables for Prairie Feed"})
    assert r.status_code == 200 and r.mimetype == "text/event-stream"
    events = sse_events(r)
    kinds = [e for e, _ in events]
    assert kinds[0] == "conversation" and kinds[-1] == "done"
    assert {"token", "thinking", "tool_start", "tool_end"} <= set(kinds)
    conv_id = events[0][1]["id"]
    done = events[-1][1]
    assert done["text"].startswith("**1,550.00 USD**")
    assert done["usage"] == {"input_tokens": 700, "output_tokens": 50, "cache_creation_tokens": 4000, "cache_read_tokens": 4000}
    # 700*3 + 50*15 + 4000*3.75 + 4000*0.30 per MTok
    assert done["costUsd"] == pytest.approx(0.01905, abs=1e-6)
    tool_end = next(d for e, d in events if e == "tool_end")

    msgs = db_rows(test_config, "SELECT role, content, stop_reason FROM message WHERE conversation_id = %s ORDER BY id", (conv_id,))
    assert [m["role"] for m in msgs] == ["USER", "ASSISTANT"] and msgs[1]["stop_reason"] == "end_turn"
    calls = db_rows(test_config, "SELECT * FROM tool_call WHERE conversation_id = %s", (conv_id,))
    assert len(calls) == 1 and calls[0]["status"] == "OK" and calls[0]["message_id"] and calls[0]["result_rows"] == 2
    usage = db_rows(test_config, "SELECT * FROM llm_usage WHERE conversation_id = %s ORDER BY id", (conv_id,))
    assert [u["round_no"] for u in usage] == [1, 2] and all(u["message_id"] for u in usage)
    assert usage[0]["user_name"] == "accountant" and usage[0]["cache_creation_tokens"] == 4000

    # follow-up question replays the history as text
    fake_llm.script = [text_reply("Two invoices.")]
    r = c.post("/api/chat", json={"message": "How many invoices?", "conversation_id": conv_id})
    assert sse_events(r)[-1][0] == "done"
    msgs_sent = fake_llm.requests[-1]["body"]["messages"]
    assert [m["role"] for m in msgs_sent] == ["user", "assistant", "user"]

    # transcript API and Excel export of the tool rows
    t = c.get(f"/api/conversations/{conv_id}").json
    assert len(t["messages"]) == 4 and t["messages"][1]["tools"][0]["name"] == "outstanding_payables"
    x = c.get(f"/api/tool-calls/{tool_end['toolCallId']}/export.xlsx")
    assert x.status_code == 200
    wb = load_workbook(io.BytesIO(x.data))
    assert "openInvoices" in wb.sheetnames
    ws = wb["openInvoices"]
    headers = [cell.value for cell in ws[4]]
    assert "invoiceNumber" in headers and ws.cell(row=5, column=headers.index("invoiceNumber") + 1).value == "PF-1001"

    # someone else cannot open it; the auditor can
    other = app.test_client()
    login(other, "steward")
    assert other.get(f"/api/conversations/{conv_id}").status_code == 403
    assert other.get(f"/api/tool-calls/{tool_end['toolCallId']}/export.xlsx").status_code == 403
    aud = app.test_client()
    login(aud, "auditor")
    assert aud.get(f"/api/tool-calls/{tool_end['toolCallId']}/export.xlsx").status_code == 200
    page = aud.get(f"/usage/conversations/{conv_id}").get_data(as_text=True)
    assert "outstanding_payables" in page and "Outstanding payables for Prairie Feed" in page


def test_audit_trail_cannot_be_deleted_or_rewritten(app, test_config):
    fake = app.config["agent_model_factory"]
    c = app.test_client()
    login(c, "accountant")
    conn = pymysql.connect(host=test_config.MYSQL_HOST, port=test_config.MYSQL_PORT, user=test_config.MYSQL_USER,
                           password=test_config.MYSQL_PASSWORD, database=test_config.MYSQL_DATABASE, autocommit=True)
    with conn, conn.cursor() as cur:
        cur.execute("INSERT INTO conversation (user_name, title, model) VALUES ('x', 't', 'm')")
        cid = cur.lastrowid
        cur.execute("INSERT INTO message (conversation_id, role, content) VALUES (%s, 'USER', 'q')", (cid,))
        mid = cur.lastrowid
        for sql in ("DELETE FROM message WHERE id = %s" % mid, "UPDATE message SET content = 'changed' WHERE id = %s" % mid,
                    "DELETE FROM conversation WHERE id = %s" % cid):
            with pytest.raises(pymysql.err.OperationalError, match="audit trail"):
                cur.execute(sql)
    assert fake is not None


def test_anthropic_errors_become_friendly_messages(app, fake_llm, test_config):
    fake_llm.script = [error_reply(429, "rate_limit_error", "Number of request tokens has exceeded your rate limit")]
    c = app.test_client()
    login(c, "storekeeper")
    events = sse_events(c.post("/api/chat", json={"message": "Items below reorder point"}))
    assert events[-1][0] == "error" and "rate limit" in events[-1][1]["message"]
    conv_id = events[0][1]["id"]
    rows = db_rows(test_config, "SELECT role, error FROM message WHERE conversation_id = %s ORDER BY id", (conv_id,))
    assert rows[1]["role"] == "ASSISTANT" and "RateLimitError" in rows[1]["error"]

    fake_llm.script = [error_reply(529, "overloaded_error", "Overloaded")]
    events = sse_events(c.post("/api/chat", json={"message": "again", "conversation_id": conv_id}))
    assert "overloaded" in events[-1][1]["message"].lower()


def test_input_validation(app):
    c = app.test_client()
    login(c, "storekeeper")
    assert c.post("/api/chat", json={"message": "  "}).status_code == 400
    assert c.post("/api/chat", json={"message": "x" * 5000}).status_code == 400
    assert c.post("/api/chat", json={"message": "hi", "conversation_id": 999999}).status_code == 404


def test_usage_dashboard_is_for_auditors_and_admins(app):
    c = app.test_client()
    login(c, "accountant")
    assert c.get("/usage").status_code == 403
    login(c, "auditor")
    page = c.get("/usage?days=7")
    assert page.status_code == 200 and "Prompt cache hits" in page.get_data(as_text=True)
    x = c.get("/usage/export.xlsx?days=7")
    assert x.status_code == 200 and set(load_workbook(io.BytesIO(x.data)).sheetnames) == {"By day", "By user", "By tool", "Tool calls"}