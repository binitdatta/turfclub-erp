"""The engine end to end on MySQL: real ChatAnthropic against the fake Messages API, real LangGraph with the MySQL
checkpointer, interrupt() and resume, the policies, and the fake ERP enforcing each service account's write role."""
from __future__ import annotations

import json
from datetime import timedelta

from workforce.engine.scheduler import WorkforceScheduler, escalate_and_expire
from workforce.engine.store import utcnow

from .fake_anthropic import text_reply, tool_reply

SMALL = {"summary": "Oats and straw for the weekend raceday.",
         "lines": [{"item_id": 3, "quantity": 16, "reason": "ERP suggestion"},
                   {"item_id": 12, "quantity": 25, "reason": "Raceday on the 21st: a little more bedding"}],
         "not_ordered": [{"item_id": 8, "reason": "Lager keg delivery is due from the brewery standing order"}]}

BIG = {"summary": "Full replenishment ahead of the raceday.",
       "lines": [{"item_id": 3, "quantity": 16, "reason": "ERP suggestion"},
                 {"item_id": 8, "quantity": 10, "reason": "Raceday bar: +25%"},
                 {"item_id": 12, "quantity": 20, "reason": "ERP suggestion"}]}


def run_row(engine, run_id):
    return engine.store.run(run_id)


def test_replenisher_auto_requisition_under_the_limit(engine, fake_llm, erp):
    fake_llm.script = [tool_reply("upcoming_race_meetings", {"days": 14}, "tu_1", preamble="Checking racedays."),
                       tool_reply("submit_proposal", SMALL, "tu_2")]
    run_id = engine.start("replenisher", "MANUAL", "buyer")
    r = run_row(engine, run_id)
    assert r["status"] == "COMPLETED", r["error"]
    posts = erp.posts("PROCUREMENT")
    assert len(posts) == 1 and posts[0][0] == "ai-replenisher"
    body = posts[0][4]
    assert body["requesterPartyId"] == 395
    assert [(l["itemId"], l["quantity"]) for l in body["lines"]] == [(3, 16.0), (12, 25.0)]
    action = engine.db.one("SELECT * FROM action WHERE run_id = %s", (run_id,))
    assert action["mode"] == "AUTO" and action["status"] == "DONE" and action["erp_reference"].startswith("REQ-2026-")
    assert action["client_id"] == "ai-replenisher"
    # the audit: one lookup, two model rounds with usage, the timeline, the facts and the proposal
    calls = engine.db.query("SELECT tool_name, status, module_code FROM tool_call WHERE run_id = %s", (run_id,))
    assert calls == [{"tool_name": "upcoming_race_meetings", "status": "OK", "module_code": "RACING"}]
    assert engine.db.scalar("SELECT COUNT(*) AS n FROM llm_usage WHERE run_id = %s", (run_id,)) == 2
    nodes = [s["node"] for s in engine.db.query("SELECT node FROM step WHERE run_id = %s ORDER BY id", (run_id,))]
    assert nodes[0] == "prepare" and "plan" in nodes and "execute" in nodes and nodes[-1] == "report"
    assert json.loads(r["proposal_json"])["summary"].startswith("Oats")
    assert "not_ordered" in r["proposal_json"]
    # the requests carried prompt caching on the system block and the last tool (submit_proposal)
    req = fake_llm.requests[0]["body"]
    assert req["system"][0]["cache_control"] == {"type": "ephemeral"}
    assert req["tools"][-1]["name"] == "submit_proposal" and req["tools"][-1]["cache_control"] == {"type": "ephemeral"}
    assert "WORKLIST" in req["messages"][0]["content"][0]["text"] if isinstance(req["messages"][0]["content"], list) \
        else "WORKLIST" in req["messages"][0]["content"]


def test_replenisher_above_limit_waits_for_a_buyer_then_resumes_with_edits(engine, fake_llm, erp):
    fake_llm.script = [tool_reply("submit_proposal", BIG, "tu_1")]
    run_id = engine.start("replenisher", "SCHEDULE", "schedule")
    assert run_row(engine, run_id)["status"] == "WAITING_APPROVAL"
    assert erp.posts() == []
    ap = engine.db.one("SELECT * FROM approval WHERE run_id = %s", (run_id,))
    assert ap["status"] == "PENDING" and ap["required_role"] == "PROCUREMENT_MANAGE"
    assert "above the $750.00 auto-approval limit" in ap["reasons"]
    assert float(ap["amount"]) == 16 * 21.5 + 10 * 145 + 20 * 6
    # the graph is paused in MySQL at await_approval
    assert engine.db.scalar("SELECT COUNT(*) AS n FROM checkpoints WHERE thread_id = %s",
                            (run_row(engine, run_id)["thread_id"],)) > 0

    # a buyer cuts the kegs to 8 and approves
    from workforce.employees.base import PlannedAction
    e = engine.roster["replenisher"]
    planned = PlannedAction(ap["action_key"], ap["kind"], ap["title"], ap["summary"], json.loads(ap["payload"]), "APPROVAL")
    edited = e.apply_edits(planned, {"qty_3": "16", "qty_8": "8", "qty_12": "20"})
    assert edited["edits"] == ["BEV-LAGER-KEG 10.0 -> 8.0"]
    assert engine.store.decide(ap["id"], "APPROVED", "buyer", "Bianca Buyer", "Eight is enough", edited)
    assert not engine.store.decide(ap["id"], "REJECTED", "other", "Other", "late", None)   # first decision wins
    engine.resume(run_id, "approved by buyer")

    r = run_row(engine, run_id)
    assert r["status"] == "COMPLETED", r["error"]
    body = erp.posts("PROCUREMENT")[0][4]
    assert [(l["itemId"], l["quantity"]) for l in body["lines"]] == [(3, 16.0), (8, 8.0), (12, 20.0)]
    action = engine.db.one("SELECT * FROM action WHERE run_id = %s", (run_id,))
    assert action["mode"] == "APPROVED" and action["approval_id"] == ap["id"] and action["status"] == "DONE"
    # resuming again does nothing (no second requisition)
    engine.resume(run_id, "again")
    assert len(erp.posts("PROCUREMENT")) == 1


def test_rejection_is_recorded_and_nothing_is_written(engine, fake_llm, erp):
    fake_llm.script = [tool_reply("submit_proposal", BIG, "tu_1")]
    run_id = engine.start("replenisher", "MANUAL", "buyer")
    ap = engine.db.one("SELECT * FROM approval WHERE run_id = %s", (run_id,))
    engine.store.decide(ap["id"], "REJECTED", "buyer", "Bianca Buyer", "Bar stock is fine until December", None)
    engine.resume(run_id, "rejected")
    assert run_row(engine, run_id)["status"] == "COMPLETED"
    assert erp.posts() == []
    action = engine.db.one("SELECT mode, status FROM action WHERE run_id = %s", (run_id,))
    assert action == {"mode": "REJECTED", "status": "SKIPPED"}


def test_nothing_to_do_costs_nothing(engine, fake_llm, erp):
    erp.below_reorder = []
    run_id = engine.start("replenisher", "SCHEDULE", "schedule")
    r = run_row(engine, run_id)
    assert r["status"] == "NOTHING_TO_DO"
    assert fake_llm.requests == []
    assert engine.db.scalar("SELECT COUNT(*) AS n FROM llm_usage") == 0


def test_items_already_covered_are_not_requisitioned_again(engine, fake_llm, erp):
    erp.requisitions.append({"id": 9, "requisitionNo": "REQ-2026-000009", "status": "SUBMITTED",
                             "lines": [{"itemId": 3, "quantity": 16}, {"itemId": 8, "quantity": 8}]})
    erp.purchase_orders.append({"id": 4, "status": "SENT", "lines": [{"itemId": 12, "sku": "BED-STRAW", "outstanding": 20}]})
    run_id = engine.start("replenisher", "SCHEDULE", "schedule")
    assert run_row(engine, run_id)["status"] == "NOTHING_TO_DO"
    assert "already cover" in run_row(engine, run_id)["summary"]


def test_text_answer_is_nudged_into_a_proposal(engine, fake_llm, erp):
    fake_llm.script = [text_reply("I think we should order oats."), tool_reply("submit_proposal", SMALL, "tu_1")]
    run_id = engine.start("replenisher", "MANUAL", "buyer")
    assert run_row(engine, run_id)["status"] == "COMPLETED"
    second = fake_llm.requests[1]["body"]
    assert second["tool_choice"] == {"type": "tool", "name": "submit_proposal"}
    assert len(erp.posts("PROCUREMENT")) == 1


def test_least_privilege_is_enforced_by_the_erp(engine, erp):
    from workforce.platform.api import ApiError
    rep = engine.platform.api_for("ai-replenisher", "x")
    try:
        rep.post("CORE", "/parties/7/status", {"status": "BLOCKED", "reason": "test"})
        raise AssertionError("the replenisher must not be able to block a party")
    except ApiError as e:
        assert e.status == 403
    col = engine.platform.api_for("ai-collections", "x")
    try:
        col.post("PROCUREMENT", "/requisitions", {"requesterPartyId": 1, "lines": []})
        raise AssertionError("the collections officer must not raise requisitions")
    except ApiError as e:
        assert e.status == 403


LETTERS = {"summary": "Two customers today: a final notice for Blue Ridge, a friendly reminder for Mia.",
           "letters": [{"party_id": 7, "subject": "Final notice: stabling fees", "opening": "We have written twice about the "
                        "stabling fees below and have not yet received payment.", "recommend_hold": True,
                        "hold_reason": "No payment for over 100 days despite two reminders."},
                       {"party_id": 11, "subject": "A quick reminder", "opening": "As a valued member, we wanted to remind you "
                        "of your hospitality bill of $86.50 from October."}]}


def test_collections_reminder_is_sent_final_notice_and_hold_wait_for_ar(engine, fake_llm, erp):
    fake_llm.script = [tool_reply("member_standing", {"party_id": 11}, "tu_1"), tool_reply("submit_proposal", LETTERS, "tu_2")]
    run_id = engine.start("collections", "SCHEDULE", "schedule")
    r = run_row(engine, run_id)
    assert r["status"] == "WAITING_APPROVAL", r["error"]
    docs = engine.db.query("SELECT * FROM document WHERE run_id = %s", (run_id,))
    assert len(docs) == 1 and docs[0]["party_id"] == 11 and docs[0]["kind"] == "REMINDER"
    body = docs[0]["body"]
    assert body.startswith("Dear Mia Rossi,") and "AR-2026-000103" in body and "$86.50" in body
    assert "prepared by the club's AI Collections Officer." in body
    approvals = {a["action_key"]: a for a in engine.store.approvals_of_run(run_id)}
    assert set(approvals) == {"letter-7", "hold-7"}
    assert all(a["required_role"] == "AR_MANAGE" for a in approvals.values())
    assert "Final notices always need" in approvals["letter-7"]["reasons"]
    assert "102 days overdue" in approvals["hold-7"]["reasons"]

    engine.store.decide(approvals["letter-7"]["id"], "APPROVED", "accountant", "Arjun Accounts", None, None)
    engine.resume(run_id, "approved")
    assert run_row(engine, run_id)["status"] == "WAITING_APPROVAL"     # the hold is still open
    final = engine.db.one("SELECT * FROM document WHERE run_id = %s AND party_id = 7", (run_id,))
    assert final["kind"] == "FINAL_NOTICE" and "approved by Arjun Accounts." in final["body"]
    assert "$1,950.00" in final["body"]
    assert erp.posts() == []

    engine.store.decide(approvals["hold-7"]["id"], "APPROVED", "accountant", "Arjun Accounts", None, None)
    engine.resume(run_id, "approved")
    assert run_row(engine, run_id)["status"] == "COMPLETED"
    posts = erp.posts("CORE")
    assert posts[0][0] == "ai-collections" and posts[0][3] == "/parties/7/status" and posts[0][4]["status"] == "BLOCKED"
    assert erp.parties[7]["status"] == "BLOCKED"

    # the next run does not write to them again inside the contact interval
    fake_llm.script = []
    run2 = engine.start("collections", "SCHEDULE", "schedule")
    assert run_row(engine, run2)["status"] == "NOTHING_TO_DO"


def test_letter_quoting_a_wrong_amount_is_held_for_a_person(engine, fake_llm, erp):
    erp.ageing = [r for r in erp.ageing if r["customerPartyId"] == 11]
    bad = {"summary": "One reminder.", "letters": [{"party_id": 11, "subject": "Reminder",
                                                    "opening": "Your balance of $99.00 is overdue."}]}
    fake_llm.script = [tool_reply("submit_proposal", bad, "tu_1")]
    run_id = engine.start("collections", "MANUAL", "accountant")
    assert run_row(engine, run_id)["status"] == "WAITING_APPROVAL"
    ap = engine.store.approvals_of_run(run_id)[0]
    assert "$99.00" in ap["reasons"]


def test_expiry_resumes_and_closes_the_run(engine, fake_llm, erp):
    fake_llm.script = [tool_reply("submit_proposal", BIG, "tu_1")]
    run_id = engine.start("replenisher", "SCHEDULE", "schedule")
    engine.db.update("UPDATE approval SET escalate_at = %s, expires_at = %s WHERE run_id = %s",
                     (utcnow() - timedelta(minutes=5), utcnow() + timedelta(hours=1), run_id))
    assert escalate_and_expire(engine) == (1, 0)
    ap = engine.db.one("SELECT * FROM approval WHERE run_id = %s", (run_id,))
    assert ap["escalated_at"] is not None and ap["status"] == "PENDING"
    engine.db.update("UPDATE approval SET expires_at = %s WHERE run_id = %s", (utcnow() - timedelta(minutes=1), run_id))
    assert escalate_and_expire(engine) == (0, 1)
    assert run_row(engine, run_id)["status"] == "COMPLETED"
    assert engine.db.one("SELECT mode, status FROM action WHERE run_id = %s", (run_id,)) == {"mode": "EXPIRED", "status": "SKIPPED"}
    events = [a["event"] for a in engine.db.query("SELECT event FROM activity ORDER BY id")]
    assert events == ["ESCALATED", "EXPIRED"]


def test_watch_starts_a_run_only_when_the_worklist_changes(engine, fake_llm, erp):
    sched = WorkforceScheduler(engine)
    sched.leader = True
    fake_llm.script = [tool_reply("submit_proposal", SMALL, "tu_1")]
    sched.watch("replenisher")
    assert engine.db.scalar("SELECT COUNT(*) AS n FROM run WHERE trigger_type = 'WATCH'") == 1
    # the run left item 8 out on purpose: same worklist -> no new run every 15 minutes
    erp.requisitions[0]["status"] = "SUBMITTED"
    sched.watch("replenisher")
    assert engine.db.scalar("SELECT COUNT(*) AS n FROM run") == 1
    # a new item drops below its reorder point -> new run
    erp.below_reorder.append({"itemId": 20, "sku": "KIT-NAPKIN", "description": "Napkins x500", "uom": "BOX", "category": "KITCHEN",
                              "onHand": 1, "reorderPoint": 4, "suggested": 6, "standardCost": 12.0})
    fake_llm.script = [tool_reply("submit_proposal", {"summary": "Napkins.", "lines": [{"item_id": 20, "quantity": 6, "reason": "x"}]}, "tu_9")]
    sched.watch("replenisher")
    assert engine.db.scalar("SELECT COUNT(*) AS n FROM run") == 2


def test_switched_off_employee_does_not_run(engine, fake_llm):
    engine.store.set_enabled("replenisher", False, "tcadmin")
    sched = WorkforceScheduler(engine)
    sched.leader = True
    sched.scheduled_run("replenisher")
    sched.watch("replenisher")
    assert engine.db.scalar("SELECT COUNT(*) AS n FROM run") == 0


def test_erp_outage_fails_the_run_cleanly(engine, fake_llm, erp):
    erp.down.add("INVENTORY")
    run_id = engine.start("replenisher", "MANUAL", "buyer")
    r = run_row(engine, run_id)
    assert r["status"] == "FAILED" and "not reachable" in r["error"]


def test_append_only_guards(engine, fake_llm, erp):
    import pymysql
    import pytest
    fake_llm.script = [tool_reply("submit_proposal", BIG, "tu_1")]
    run_id = engine.start("replenisher", "MANUAL", "buyer")
    ap = engine.db.one("SELECT id FROM approval WHERE run_id = %s", (run_id,))
    engine.store.decide(ap["id"], "REJECTED", "buyer", "Bianca", "no", None)
    with pytest.raises(pymysql.err.OperationalError):
        engine.db.update("UPDATE approval SET status = 'APPROVED' WHERE id = %s", (ap["id"],))
    with pytest.raises(pymysql.err.OperationalError):
        engine.db.update("UPDATE approval SET payload = JSON_OBJECT('x', 1) WHERE id = %s", (ap["id"],))
    with pytest.raises(pymysql.err.OperationalError):
        engine.db.update("DELETE FROM step WHERE run_id = %s", (run_id,))
    with pytest.raises(pymysql.err.OperationalError):
        engine.db.update("DELETE FROM run WHERE id = %s", (run_id,))
