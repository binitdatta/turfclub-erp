"""Every page of the web app, the role rules, CSRF, and the approve flow through the browser-facing routes."""
from __future__ import annotations

from .conftest import login
from .fake_anthropic import tool_reply
from .test_engine import BIG, LETTERS, SMALL


def engine_of(app):
    return app.extensions["workforce.engine"]


def waiting_requisition(app, fake_llm):
    fake_llm.script = [tool_reply("upcoming_race_meetings", {}, "tu_0"), tool_reply("submit_proposal", BIG, "tu_1")]
    run_id = engine_of(app).start("replenisher", "SCHEDULE", "schedule")
    ap = engine_of(app).db.one("SELECT id FROM approval WHERE run_id = %s", (run_id,))
    return run_id, ap["id"]


def test_landing_is_public_and_describes_the_workforce(app):
    c = app.test_client()
    r = c.get("/")
    html = r.get_data(as_text=True)
    assert r.status_code == 200
    for text in ("AI Stores Replenisher", "AI Collections Officer", "service-account-ai-replenisher", "SVC_REQUISITION_CREATE",
                 "SVC_ACCOUNT_HOLD", "langgraph-checkpoint-mysql", "APScheduler", 'id="architecture"', "turfbot-theme.css",
                 "Human in the loop"):
        assert text in html, text
    assert "<svg" not in html
    assert c.get("/health").get_json()["status"] == "UP"


def test_pages_need_sign_in(app):
    c = app.test_client()
    for path in ("/inbox", "/employees", "/activity", "/usage"):
        r = c.get(path)
        assert r.status_code == 302 and "/login" in r.headers["Location"], path


def test_buyer_sees_and_approves_a_requisition_with_changes(app, fake_llm, erp):
    app.config["WTF_CSRF_ENABLED"] = False
    run_id, approval_id = waiting_requisition(app, fake_llm)
    c = app.test_client()
    login(c, "buyer")
    inbox = c.get("/inbox").get_data(as_text=True)
    assert "Requisition: 3 items" in inbox and f"/tasks/{approval_id}" in inbox
    page = c.get(f"/tasks/{approval_id}").get_data(as_text=True)
    assert "auto-approval limit" in page and 'name="qty_8"' in page and "upcoming_race_meetings" in page
    r = c.post(f"/tasks/{approval_id}/decide", data={"decision": "APPROVE", "qty_3": "16", "qty_8": "6", "qty_12": "20",
                                                     "comment": "Six kegs"})
    assert r.status_code == 302
    run = engine_of(app).store.run(run_id)
    assert run["status"] == "COMPLETED", run["error"]
    body = erp.posts("PROCUREMENT")[0][4]
    assert [l["quantity"] for l in body["lines"]] == [16.0, 6.0, 20.0]
    done = c.get(f"/tasks/{approval_id}").get_data(as_text=True)
    assert "Approved" in done and "REQ-2026-" in done and "BEV-LAGER-KEG 10.0 -&gt; 6.0" in done
    act = engine_of(app).db.one("SELECT actor, event FROM activity WHERE approval_id = %s", (approval_id,))
    assert act == {"actor": "buyer", "event": "APPROVED"}


def test_reject_needs_a_reason(app, fake_llm, erp):
    app.config["WTF_CSRF_ENABLED"] = False
    run_id, approval_id = waiting_requisition(app, fake_llm)
    c = app.test_client()
    login(c, "buyer")
    r = c.post(f"/tasks/{approval_id}/decide", data={"decision": "REJECT", "comment": ""})
    assert r.status_code == 400 and "Say why you reject it" in r.get_data(as_text=True)
    r = c.post(f"/tasks/{approval_id}/decide", data={"decision": "REJECT", "comment": "Not before the sale"})
    assert r.status_code == 302
    assert engine_of(app).store.run(run_id)["status"] == "COMPLETED" and erp.posts() == []


def test_only_the_named_role_may_decide(app, fake_llm):
    app.config["WTF_CSRF_ENABLED"] = False
    run_id, approval_id = waiting_requisition(app, fake_llm)
    for who, view, decide in (("accountant", 403, 403), ("auditor", 200, 403), ("storekeeper", 200, 403), ("tcadmin", 200, 302)):
        c = app.test_client()
        login(c, who)
        assert c.get(f"/tasks/{approval_id}").status_code == view, who
        r = c.post(f"/tasks/{approval_id}/decide", data={"decision": "REJECT", "comment": "no"})
        assert r.status_code == decide, who


def test_csrf_is_enforced(app, fake_llm):
    app.config["WTF_CSRF_ENABLED"] = True
    run_id, approval_id = waiting_requisition(app, fake_llm)
    c = app.test_client()
    login(c, "buyer")
    r = c.post(f"/tasks/{approval_id}/decide", data={"decision": "APPROVE"})
    assert r.status_code == 400 and "The form expired" in r.get_data(as_text=True)
    assert engine_of(app).store.approval(approval_id)["status"] == "PENDING"


def test_roster_run_now_and_switch(app, fake_llm, erp):
    app.config["WTF_CSRF_ENABLED"] = False
    c = app.test_client()
    login(c, "storekeeper")
    page = c.get("/employees").get_data(as_text=True)
    assert "Rex" in page and "Cleo" not in page              # storekeeper only sees the replenisher
    assert c.post("/employees/replenisher/run").status_code == 403      # may watch, not operate
    assert c.post("/employees/replenisher/toggle").status_code == 403
    login(c, "buyer")
    fake_llm.script = [tool_reply("submit_proposal", SMALL, "tu_1")]
    r = c.post("/employees/replenisher/run")
    assert r.status_code == 302 and "/runs/" in r.headers["Location"]
    run_page = c.get(r.headers["Location"]).get_data(as_text=True)
    assert "Completed" in run_page and "REQ-2026-" in run_page and "submit_proposal" not in run_page.split("Lookups")[1][:200]
    login(c, "tcadmin")
    assert c.post("/employees/collections/toggle").status_code == 302
    assert not engine_of(app).store.is_enabled("collections")
    assert "Switched off" in c.get("/employees").get_data(as_text=True)
    detail = c.get("/employees/collections").get_data(as_text=True)
    assert "Job description" in detail and "Cleo, the AI Collections Officer" in detail


def test_activity_run_letters_and_usage(app, fake_llm, erp):
    fake_llm.script = [tool_reply("submit_proposal", LETTERS, "tu_1")]
    run_id = engine_of(app).start("collections", "SCHEDULE", "schedule")
    c = app.test_client()
    login(c, "accountant")
    act = c.get("/activity").get_data(as_text=True)
    assert f"/runs/{run_id}" in act and "Mia Rossi" in act
    run = c.get(f"/runs/{run_id}").get_data(as_text=True)
    assert "Waiting Approval" in run and "Final notice to Blue Ridge" in run
    doc_id = engine_of(app).db.scalar("SELECT id FROM document WHERE run_id = %s", (run_id,))
    letter = c.get(f"/documents/{doc_id}").get_data(as_text=True)
    assert "Dear Mia Rossi" in letter
    assert c.get("/usage").status_code == 403                 # accountant is not an auditor
    login(c, "buyer")
    assert c.get(f"/runs/{run_id}").status_code == 403        # buyer does not see collections work
    login(c, "auditor")
    usage = c.get("/usage")
    assert usage.status_code == 200 and "Cleo - AI Collections Officer" in usage.get_data(as_text=True)
    xlsx = c.get("/usage/export.xlsx")
    assert xlsx.status_code == 200 and xlsx.data[:2] == b"PK"
    tote = app.test_client()
    login(tote, "tote")                                   # wagering has no AI employee
    assert tote.get("/activity").status_code == 403


def test_inbox_badge_counts_pending(app, fake_llm):
    waiting_requisition(app, fake_llm)
    c = app.test_client()
    login(c, "buyer")
    html = c.get("/employees").get_data(as_text=True)
    assert 'tc-nav-badge">1<' in html
