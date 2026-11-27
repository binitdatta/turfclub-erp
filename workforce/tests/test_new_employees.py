"""Nova, Ava, Theo, Iris, Lena and Felix: their policies on their own, each one end to end on MySQL (real LangGraph,
ChatAnthropic against the fake Messages API, the fake ERP enforcing every service account's write role), and every
new approval page rendered through the web app."""
from __future__ import annotations

import json
from datetime import date
from types import SimpleNamespace

import pytest

from workforce.config import Config
from workforce.employees.base import APPROVAL, AUTO, SKIP, EditError, Facts, PlannedAction
from workforce.employees.ap_clerk import employee as ava
from workforce.employees.events_coordinator import employee as felix
from workforce.employees.membership_officer import employee as iris
from workforce.employees.reconciler import employee as theo
from workforce.employees.steward_aide import employee as nova

from .conftest import login
from .fake_anthropic import tool_reply


def run_row(engine, run_id):
    return engine.store.run(run_id)


def approvals(engine, run_id) -> dict[str, dict]:
    return {a["action_key"]: a for a in engine.store.approvals_of_run(run_id)}


def approve(engine, ap, user, name, edits=None):
    assert engine.store.decide(ap["id"], "APPROVED", user, name, None, edits)
    engine.resume(ap["run_id"], f"approved by {user}")


def docs(engine, run_id):
    return engine.db.query("SELECT * FROM document WHERE run_id = %s ORDER BY id", (run_id,))


@pytest.fixture()
def ctx():
    cfg = Config()
    cfg.MAIL_MODE = "log"
    return SimpleNamespace(cfg=cfg, today=date(2026, 11, 26))


# ============================================================================= the roster

def test_the_roster_has_eight_employees_with_least_privilege(engine):
    roster = engine.roster
    assert list(roster) == ["replenisher", "collections", "steward_aide", "ap_clerk", "reconciler", "membership", "licensing", "events"]
    assert [e.name for e in roster.values()] == ["Rex", "Cleo", "Nova", "Ava", "Theo", "Iris", "Lena", "Felix"]
    roles = [e.write_role for e in roster.values() if e.write_role]
    assert len(roles) == len(set(roles)) == 6                      # one write role each, never shared
    assert roster["licensing"].write_role == "" and roster["events"].write_role == ""
    assert len({e.client_id for e in roster.values()}) == 8
    for e in roster.values():
        assert e.prompt.strip() and e.toolbox.list() and e.autonomy and e.settings(engine.cfg)


def test_least_privilege_for_the_new_service_accounts(engine):
    from workforce.platform.api import ApiError
    attempts = [("ai-licensing", "RACING", "/races/501/entries/9001/scratch", {"reason": "x"}),
                ("ai-events", "MEMBERSHIP", "/members/202/suspend", {"reason": "x"}),
                ("ai-steward-aide", "AP", "/invoices/801/status", {"action": "APPROVE", "reason": "x"}),
                ("ai-ap-clerk", "TREASURY", "/reconciliations/61/matches", {"bankTransactionId": 3001, "journalLineId": 5001}),
                ("ai-reconciler", "AP", "/invoices/801/status", {"action": "APPROVE", "reason": "x"}),
                ("ai-membership", "CORE", "/parties/12/status", {"status": "BLOCKED", "reason": "x"})]
    for client, module, path, body in attempts:
        api = engine.platform.api_for(client, "x")
        with pytest.raises(ApiError) as e:
            api.post(module, path, body)
        assert e.value.status == 403, (client, path)


# ============================================================================= Nova - AI Raceday Steward's Aide

RUNNER = {"raceId": 501, "race": "R3 Prairie Sprint", "meetingId": 41, "meetingCode": "RSTC-X", "meetingDate": "2026-11-28",
          "scheduledStart": "2026-11-28T14:10:00", "scratchDeadline": "2026-11-28T13:40:00", "minutesToScratchDeadline": 2000,
          "deadlinePassed": False, "entryId": 9001, "saddlecloth": 1, "horseId": 21, "horse": "Copper Comet", "jockey": "Jade Rider",
          "trainerPartyId": 32, "trainer": "Tom Trainer", "trainerEmail": "tom@example.com", "versionNo": 3,
          "problems": ["Copper Comet: under a medical (vet) withdrawal until 2026-12-01"], "noticeSentAt": None}


def nova_facts(**changes):
    return Facts(False, "1 runner", {"runners": [{**RUNNER, **changes}]})


def test_nova_notice_is_automatic_and_a_scratch_needs_a_steward(ctx):
    actions = nova.plan(ctx, nova_facts(), {"summary": "x", "runners": [{"entry_id": 9001, "recommendation": "SCRATCH",
                                                                          "notice": "Your runner cannot start.", "reason": "Vet."}]})
    by = {a.key: a for a in actions}
    assert by["notice-9001"].mode == AUTO and "Copper Comet: under a medical" in by["notice-9001"].payload["body"]
    assert by["scratch-9001"].mode == APPROVAL and "always need a steward" in by["scratch-9001"].reasons[0]


def test_nova_proposes_a_scratch_by_policy_close_to_the_deadline(ctx):
    actions = nova.plan(ctx, nova_facts(minutesToScratchDeadline=90),
                        {"summary": "x", "runners": [{"entry_id": 9001, "recommendation": "NOTIFY_TRAINER", "reason": "Fixable."}]})
    scratch = next(a for a in actions if a.kind == "SCRATCH_RUNNER")
    assert scratch.mode == APPROVAL and any("90 minutes before the scratch deadline" in r for r in scratch.reasons)


def test_nova_changes_nothing_after_the_deadline(ctx):
    [a] = nova.plan(ctx, nova_facts(deadlinePassed=True, minutesToScratchDeadline=-5), None)
    assert a.mode == SKIP and "deadline" in a.title


def test_nova_end_to_end(engine, fake_llm, erp):
    proposal = {"summary": "Copper Comet is under a vet withdrawal past race day.",
                "runners": [{"entry_id": 9001, "recommendation": "SCRATCH", "notice": "The registry shows a veterinary "
                             "withdrawal for Copper Comet that runs past race day.", "reason": "Withdrawal ends after race day."}]}
    fake_llm.script = [tool_reply("horse_details", {"horse_id": 21}, "tu_1"), tool_reply("submit_proposal", proposal, "tu_2")]
    run_id = engine.start("steward_aide", "WATCH", "schedule")
    assert run_row(engine, run_id)["status"] == "WAITING_APPROVAL", run_row(engine, run_id)["error"]
    [notice] = docs(engine, run_id)
    assert notice["kind"] == "TRAINER_NOTICE" and notice["recipient"] == "tom@example.com" and notice["party_id"] == 32
    assert "Dear Tom Trainer" in notice["body"] and "Scratch deadline" in notice["body"]
    ap = approvals(engine, run_id)["scratch-9001"]
    assert ap["required_role"] == "RACING_MANAGE" and erp.posts() == []
    approve(engine, ap, "steward", "Stella Steward")
    assert run_row(engine, run_id)["status"] == "COMPLETED"
    [post] = erp.posts("RACING")
    assert post[0] == "ai-steward-aide" and post[3] == "/races/501/entries/9001/scratch" and post[4]["versionNo"] == 3
    assert erp.entry(9001)[1]["status"] == "SCRATCHED"
    # the scratched runner is no longer live, so the next check finds nothing to do
    assert run_row(engine, engine.start("steward_aide", "WATCH", "schedule"))["status"] == "NOTHING_TO_DO"


def test_nova_all_clear_costs_nothing(engine, fake_llm, erp):
    erp.problems = {}
    run_id = engine.start("steward_aide", "SCHEDULE", "schedule")
    assert run_row(engine, run_id)["status"] == "NOTHING_TO_DO" and fake_llm.requests == []
    assert "pass the pre-race checks" in run_row(engine, run_id)["summary"]


# ============================================================================= Ava - AI Accounts Payable Clerk

AVA = {"summary": "Two clean feed invoices; one over-charged.",
       "invoices": [{"invoice_id": 801, "decision": "APPROVE", "reason": "Matches PO-2026-000014 and the goods receipt."},
                    {"invoice_id": 802, "decision": "APPROVE", "reason": "Matches the hay contract order."},
                    {"invoice_id": 803, "decision": "QUERY_SUPPLIER", "reason": "Charged more than received.",
                     "query": "We have received goods worth $430.00 against this order line, but the invoice charges $512.00. "
                              "Please send a credit note or the delivery note for the rest."}]}


def test_ava_never_approves_a_failed_match(ctx):
    r = {"invoiceId": 803, "reference": "API-3", "invoiceNumber": "PF-1179", "supplier": "Prairie", "supplierPartyId": 50,
         "supplierEmail": "a@x", "poNumber": "PO-13", "invoiceDate": "2026-11-21", "dueDate": "2026-12-21", "currency": "USD",
         "grossAmount": 512.0, "linesTotal": 512.0, "lineCount": 1, "linesWithoutPo": 0, "versionNo": 2, "matchOk": False,
         "problems": ["over-invoiced"], "match": [], "possibleDuplicates": []}
    [a] = ava.plan(ctx, Facts(False, "1", {"invoices": [r]}), {"summary": "x", "invoices": [{"invoice_id": 803, "decision": "APPROVE",
                                                                                              "reason": "Looks fine."}]})
    assert a.mode == SKIP and any("match fails" in n for n in a.reasons)


def test_ava_end_to_end(engine, fake_llm, erp):
    fake_llm.script = [tool_reply("invoice_details", {"invoice_id": 803}, "tu_1"), tool_reply("submit_proposal", AVA, "tu_2")]
    run_id = engine.start("ap_clerk", "SCHEDULE", "schedule")
    assert run_row(engine, run_id)["status"] == "WAITING_APPROVAL", run_row(engine, run_id)["error"]
    posts = erp.posts("AP")
    assert len(posts) == 1 and posts[0][0] == "ai-ap-clerk" and posts[0][3] == "/invoices/801/status"
    assert posts[0][4]["action"] == "APPROVE" and posts[0][4]["versionNo"] == 2
    [query] = docs(engine, run_id)
    assert query["kind"] == "SUPPLIER_QUERY" and query["recipient"] == "accounts@prairiefeed.example"
    assert "PF-1179" in query["body"] and "$512.00" in query["body"]
    aps = approvals(engine, run_id)
    assert set(aps) == {"approve-802"} and aps["approve-802"]["required_role"] == "AP_MANAGE"
    assert "above the $2,500.00 auto-approval limit" in aps["approve-802"]["reasons"]
    approve(engine, aps["approve-802"], "accountant", "Arjun Accounts")
    assert run_row(engine, run_id)["status"] == "COMPLETED"
    assert [i["status"] for i in erp.ap_invoices if i["id"] in (801, 802, 803)] == ["APPROVED", "APPROVED", "DRAFT"]
    # 803 was queried with the supplier: not reviewed (or paid for) again tomorrow
    assert run_row(engine, engine.start("ap_clerk", "SCHEDULE", "schedule"))["status"] == "NOTHING_TO_DO"


def test_ava_holds_a_possible_duplicate_for_ap(engine, fake_llm, erp):
    erp.ap_invoices[3]["grossAmount"] = 860.0          # last month's PF-1101 had the same amount
    erp.ap_invoices = [i for i in erp.ap_invoices if i["id"] in (801, 790)]
    fake_llm.script = [tool_reply("submit_proposal", {"summary": "x", "invoices": [AVA["invoices"][0]]}, "tu_1")]
    run_id = engine.start("ap_clerk", "MANUAL", "accountant")
    ap = approvals(engine, run_id)["approve-801"]
    assert "Possible duplicate of PF-1101 (same amount within 45 days, PAID)" in ap["reasons"]
    assert erp.posts() == []


# ============================================================================= Theo - AI Treasury Reconciler

THEO = {"summary": "Matched the card settlement and the prize cheque; booked the monthly fee.",
        "lines": [{"transaction_id": 3001, "action": "MATCH", "journal_line_id": 5001, "reason": "Brasserie Z-report."},
                  {"transaction_id": 3002, "action": "MATCH", "journal_line_id": 5003, "reason": "Cheque 4471 is prize payout PRZ-0187."},
                  {"transaction_id": 3003, "action": "POST_TO_GL", "reason": "The usual monthly account fee."}]}


def test_theo_matches_only_to_an_erp_candidate(ctx):
    line = {"reconciliationId": 61, "bankAccount": "B", "transactionId": 3001, "valueDate": "2026-11-23", "bankReference": "R",
            "description": None, "amount": 10.0, "sentToGlAlready": False,
            "candidates": [{"journalLineId": 5001, "journalNo": "J1", "journalDate": "2026-11-23", "daysApart": 0}]}
    [a] = theo.plan(ctx, Facts(False, "1", {"lines": [line]}),
                    {"summary": "x", "lines": [{"transaction_id": 3001, "action": "MATCH", "journal_line_id": 9999, "reason": "?"}]})
    assert a.mode == SKIP and any("not one of the ERP's candidates" in r for r in a.reasons)
    [b] = theo.plan(ctx, Facts(False, "1", {"lines": [line]}),
                    {"summary": "x", "lines": [{"transaction_id": 3001, "action": "POST_TO_GL", "reason": "fee"}]})
    assert b.mode == SKIP and any("match it instead" in r for r in b.reasons)


def test_theo_end_to_end(engine, fake_llm, erp):
    fake_llm.script = [tool_reply("gl_journal", {"journal_id": 93}, "tu_1"), tool_reply("submit_proposal", THEO, "tu_2")]
    run_id = engine.start("reconciler", "WATCH", "schedule")
    assert run_row(engine, run_id)["status"] == "WAITING_APPROVAL", run_row(engine, run_id)["error"]
    posts = erp.posts("TREASURY")
    assert [(p[0], p[3]) for p in posts] == [("ai-reconciler", "/reconciliations/61/matches"),
                                             ("ai-reconciler", "/bank-transactions/3003/post-to-gl")]
    ap = approvals(engine, run_id)["match-3002"]
    assert ap["required_role"] == "TREASURY_MANAGE" and "one of 2 GL candidates" in ap["reasons"]
    approve(engine, ap, "accountant", "Arjun Accounts")
    assert run_row(engine, run_id)["status"] == "COMPLETED"
    assert erp.posts("TREASURY")[-1][4] == {"bankTransactionId": 3002, "journalLineId": 5003,
                                            "reason": "AI reconciler: Cheque 4471 is prize payout PRZ-0187."}
    # the fee was sent to the GL and has no candidate yet: never sent twice, nothing to do
    assert run_row(engine, engine.start("reconciler", "WATCH", "schedule"))["status"] == "NOTHING_TO_DO"


# ============================================================================= Iris - AI Membership Officer

IRIS = {"summary": "One renewal reminder; one renewal unpaid six weeks into the season.",
        "members": [{"member_id": 201, "message": "Thank you for seven seasons with us - we would love to see you on the members' "
                     "lawn again next year.", "reason": "Long-standing member."},
                    {"member_id": 202, "recommend_suspension": True, "message": "We wrote about your renewal in October and "
                     "have not received payment.", "reason": "No payment and no reply to two reminders."}]}


def test_iris_end_to_end(engine, fake_llm, erp):
    fake_llm.script = [tool_reply("customer_balance", {"party_id": 12}, "tu_1"), tool_reply("submit_proposal", IRIS, "tu_2")]
    run_id = engine.start("membership", "SCHEDULE", "schedule")
    assert run_row(engine, run_id)["status"] == "WAITING_APPROVAL", run_row(engine, run_id)["error"]
    [reminder] = docs(engine, run_id)
    assert reminder["kind"] == "RENEWAL_REMINDER" and reminder["party_id"] == 11 and "$1,200.00" in reminder["body"]
    ap = approvals(engine, run_id)["suspend-202"]
    assert ap["required_role"] == "MEMBERSHIP_MANAGE" and "unpaid" in ap["reasons"] and erp.posts() == []
    approve(engine, ap, "memberdesk", "Mia Members")
    assert run_row(engine, run_id)["status"] == "COMPLETED"
    [post] = erp.posts("MEMBERSHIP")
    assert post[0] == "ai-membership" and post[3] == "/members/202/suspend" and post[4]["versionNo"] == 7
    notice = docs(engine, run_id)[-1]
    assert notice["kind"] == "SUSPEND_MEMBERSHIP" and "AR-2026-000140" in notice["body"] and "approved by Mia Members." in notice["body"]
    assert erp.renewals[0]["member"]["status"] == "SUSPENDED"


def test_iris_never_suspends_when_ar_shows_the_fee_paid(engine, fake_llm, erp):
    erp.ar_balances = {}
    erp.expiring = []
    run_id = engine.start("membership", "SCHEDULE", "schedule")
    assert run_row(engine, run_id)["status"] == "NOTHING_TO_DO" and fake_llm.requests == []


def test_iris_edits_need_a_reason(ctx):
    a = PlannedAction("suspend-1", "SUSPEND_MEMBERSHIP", "t", "s", {"reason": "r", "subject": "s", "body": "b"}, APPROVAL)
    with pytest.raises(EditError):
        iris.apply_edits(a, {"reason": " ", "subject": "s", "body": "b"})


# ============================================================================= Lena - AI Licensing Officer

def test_lena_end_to_end_writes_but_never_changes_the_erp(engine, fake_llm, erp):
    proposal = {"summary": "Sam Saddle's jockey licence ends the day before he rides Night Ledger.",
                "licences": [{"licence_id": 701, "message": "Your jockey licence ends tomorrow.", "reason": "Engaged on race day."},
                             {"licence_id": 702, "message": "Your trainer's licence is due for renewal next month.", "reason": "Routine."}]}
    fake_llm.script = [tool_reply("participant", {"party_id": 33}, "tu_1"), tool_reply("submit_proposal", proposal, "tu_2")]
    run_id = engine.start("licensing", "SCHEDULE", "schedule")
    assert run_row(engine, run_id)["status"] == "WAITING_APPROVAL", run_row(engine, run_id)["error"]
    [routine] = docs(engine, run_id)
    assert routine["kind"] == "LICENCE_REMINDER" and routine["recipient"] == "tom@example.com"
    ap = approvals(engine, run_id)["licence-701"]
    assert ap["kind"] == "LICENCE_URGENT" and ap["required_role"] == "PARTICIPANT_MANAGE"
    assert "Night Ledger" in json.loads(ap["payload"])["body"]
    approve(engine, ap, "registrar", "Rita Registrar")
    assert run_row(engine, run_id)["status"] == "COMPLETED"
    assert docs(engine, run_id)[-1]["kind"] == "LICENCE_URGENT"
    assert erp.posts() == []                               # SVC_READ only


# ============================================================================= Felix - AI Events Coordinator

FELIX = {"summary": "The dinner is nearly full on a raceday weekend; the jazz evening needs a push.",
         "briefings": [{"event_id": 71, "notes": "Nearly full and a raceday the same weekend: staff the bar for a full house."}],
         "promotions": [{"event_id": 72, "subject": "Jazz on the Lawn - join us", "message": "Bring friends for a summer evening "
                         "of jazz on the lawn - tickets are $35.00.", "reason": "Only 20% booked with nine days to go."}]}


def test_felix_holds_a_promotion_that_quotes_another_price(ctx):
    e = {"eventId": 72, "title": "Jazz", "startAt": "2026-12-05T17:00:00", "outlet": "LAWN", "daysToGo": 9, "capacity": 200,
         "booked": 40, "placesLeft": 160, "fillPct": 20, "price": 35.0}
    [a] = felix.plan(ctx, Facts(False, "1", {"promotions": [e]}),
                     {"summary": "x", "promotions": [{"event_id": 72, "message": "Only $25 tonight!"}]})
    assert a.mode == APPROVAL and any("$25" in r for r in a.reasons)


def test_felix_end_to_end(engine, fake_llm, erp):
    fake_llm.script = [tool_reply("race_meetings", {"days": 14}, "tu_1"), tool_reply("submit_proposal", FELIX, "tu_2")]
    run_id = engine.start("events", "SCHEDULE", "schedule")
    assert run_row(engine, run_id)["status"] == "WAITING_APPROVAL", run_row(engine, run_id)["error"]
    [brief] = docs(engine, run_id)
    assert brief["kind"] == "EVENT_BRIEF" and brief["recipient"] == "hospitality@rstc.example"
    assert "104 of 120" in brief["body"] and "Raceday: RSTC-" in brief["body"]
    ap = approvals(engine, run_id)["promo-72"]
    assert ap["required_role"] == "HOSPITALITY_MANAGE"
    approve(engine, ap, "hospitality", "Hugo Hospitality")
    assert docs(engine, run_id)[-1]["recipient"] == "members@rstc.example"
    assert erp.posts() == []
    assert run_row(engine, engine.start("events", "SCHEDULE", "schedule"))["status"] == "NOTHING_TO_DO"


# ============================================================================= the web app: every new approval page

def test_every_new_approval_page_renders_for_its_approver(app, fake_llm, erp):
    eng = app.extensions["workforce.engine"]
    cases = [("steward_aide", {"summary": "x", "runners": [{"entry_id": 9001, "recommendation": "SCRATCH", "reason": "Vet."}]},
              "steward", "scratch-9001", "service-account-ai-steward-aide"),
             ("ap_clerk", AVA, "accountant", "approve-802", "PO-2026-000015/1"),
             ("reconciler", THEO, "accountant", "match-3002", "JE-2026-000093"),
             ("membership", IRIS, "memberdesk", "suspend-202", "MBR-REN-2026-0042"),
             ("licensing", {"summary": "x", "licences": [{"licence_id": 701, "message": "Renew.", "reason": "x"}]},
              "registrar", "licence-701", "Night Ledger"),
             ("events", FELIX, "hospitality", "promo-72", "40 of 200 places")]
    c = app.test_client()
    for code, proposal, user, key, text in cases:
        fake_llm.script = [tool_reply("submit_proposal", proposal, f"tu_{code}")]
        run_id = eng.start(code, "MANUAL", "tcadmin")
        ap = approvals(eng, run_id)[key]
        login(c, user)
        page = c.get(f"/tasks/{ap['id']}")
        html = page.get_data(as_text=True)
        assert page.status_code == 200 and text in html and 'value="APPROVE"' in html, (code, text)
        assert f"/tasks/{ap['id']}" in c.get("/inbox").get_data(as_text=True), code
    login(c, "tcadmin")
    roster = c.get("/employees").get_data(as_text=True)
    for name in ("Nova", "Ava", "Theo", "Iris", "Lena", "Felix"):
        assert name in roster
    assert "read only" in roster
    landing = app.test_client().get("/").get_data(as_text=True)
    for text in ("AI Raceday Steward&#39;s Aide", "SVC_BANK_RECON", "ai-events", "Lena and Felix can only read"):
        assert text in landing, text
