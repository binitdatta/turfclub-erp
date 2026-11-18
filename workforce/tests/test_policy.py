"""The deterministic policies on their own: what the AI may do alone, what needs a person, and what is ignored."""
from __future__ import annotations

from datetime import date
from types import SimpleNamespace

import pytest

from workforce.config import Config
from workforce.employees.base import APPROVAL, AUTO, SKIP, EditError, Facts
from workforce.employees.collections_officer import employee as col
from workforce.employees.replenisher import employee as rep


@pytest.fixture()
def ctx():
    cfg = Config()
    cfg.MAIL_MODE = "log"
    return SimpleNamespace(cfg=cfg, today=date(2026, 11, 15))


WORK = [{"itemId": 3, "sku": "FEED-OATS-25", "description": "Oats 25 kg", "uom": "BAG", "reorderPoint": 10.0, "netToOrder": 16.0,
         "standardCost": 21.5},
        {"itemId": 8, "sku": "BEV-LAGER-KEG", "description": "Lager keg", "uom": "KEG", "reorderPoint": 6.0, "netToOrder": 8.0,
         "standardCost": 145.0}]


def facts():
    return Facts(False, "2 items", {"worklist": WORK, "requesterPartyId": 395, "requester": "AI Stores Replenisher"})


def test_small_requisition_is_automatic(ctx):
    [a] = rep.plan(ctx, facts(), {"summary": "Oats.", "lines": [{"item_id": 3, "quantity": 16, "reason": "x"}]})
    assert a.mode == AUTO and a.amount == 344.0 and a.payload["lines"][0]["neededBy"] == "2026-11-22"


def test_above_the_limit_needs_a_buyer(ctx):
    [a] = rep.plan(ctx, facts(), {"summary": "All.", "lines": [{"item_id": 3, "quantity": 16, "reason": "x"},
                                                              {"item_id": 8, "quantity": 8, "reason": "y"}]})
    assert a.mode == APPROVAL and a.amount == 1504.0 and "auto-approval limit" in a.reasons[0]


def test_quantity_is_capped_and_price_checked(ctx):
    [a] = rep.plan(ctx, facts(), {"summary": "x", "lines": [{"item_id": 3, "quantity": 500, "estimated_unit_cost": 40, "reason": "x"}]})
    assert a.mode == APPROVAL
    assert a.payload["lines"][0]["quantity"] == 48.0                      # 3 x 16
    assert any("capped" in r for r in a.reasons) and any("standard cost" in r for r in a.reasons)


def test_items_not_on_the_worklist_are_ignored(ctx):
    [a] = rep.plan(ctx, facts(), {"summary": "x", "lines": [{"item_id": 99, "quantity": 1, "reason": "x"},
                                                           {"item_id": 3, "quantity": 2, "reason": "x"},
                                                           {"item_id": 3, "quantity": 2, "reason": "dup"}]})
    assert [l["itemId"] for l in a.payload["lines"]] == [3]
    assert any("not on the worklist" in n for n in a.payload["notes"]) and any("duplicate" in n for n in a.payload["notes"])


def test_no_proposal_falls_back_to_erp_quantities_and_a_person(ctx):
    [a] = rep.plan(ctx, facts(), None)
    assert a.mode == APPROVAL and len(a.payload["lines"]) == 2 and "did not produce a proposal" in a.reasons[1]


def test_nothing_proposed_is_a_skip(ctx):
    [a] = rep.plan(ctx, facts(), {"summary": "Nothing now.", "lines": []})
    assert a.mode == SKIP


def test_auto_limit_zero_means_every_requisition_is_approved(ctx, monkeypatch):
    monkeypatch.setenv("REPLENISHER_AUTO_LIMIT", "0")
    [a] = rep.plan(ctx, facts(), {"summary": "x", "lines": [{"item_id": 3, "quantity": 1, "reason": "x"}]})
    assert a.mode == APPROVAL


def test_buyer_edits(ctx):
    [a] = rep.plan(ctx, facts(), {"summary": "x", "lines": [{"item_id": 3, "quantity": 16, "reason": "x"},
                                                           {"item_id": 8, "quantity": 8, "reason": "y"}]})
    edited = rep.apply_edits(a, {"qty_3": "10", "qty_8": "0"})
    assert [l["quantity"] for l in edited["lines"]] == [10.0] and edited["estimatedTotal"] == 215.0
    assert edited["edits"] == ["FEED-OATS-25 16.0 -> 10.0", "removed BEV-LAGER-KEG"]
    with pytest.raises(EditError):
        rep.apply_edits(a, {"qty_3": "0", "qty_8": "0"})
    with pytest.raises(EditError):
        rep.apply_edits(a, {"qty_3": "-1"})


CUSTOMERS = [
    {"partyId": 7, "customer": "Blue Ridge Bloodstock LLC", "email": "office@blueridge.example", "partyStatus": "ACTIVE",
     "stage": "FINAL_NOTICE", "maxDaysOverdue": 102, "totalOverdue": 1950.0, "holdCandidate": True,
     "holdReason": "102 days overdue with $1,950.00 outstanding",
     "invoices": [{"invoiceNumber": "AR-1", "dueDate": "2026-08-05", "daysOverdue": 102, "balance": 1200.0},
                  {"invoiceNumber": "AR-2", "dueDate": "2026-09-05", "daysOverdue": 71, "balance": 750.0}]},
    {"partyId": 11, "customer": "Mia Rossi", "email": "mia@example.com", "partyStatus": "ACTIVE", "stage": "REMINDER",
     "maxDaysOverdue": 15, "totalOverdue": 86.5, "holdCandidate": False, "holdReason": None,
     "invoices": [{"invoiceNumber": "AR-3", "dueDate": "2026-10-31", "daysOverdue": 15, "balance": 86.5}]},
    {"partyId": 12, "customer": "Kim Lee", "email": None, "partyStatus": "ACTIVE", "stage": "SECOND_NOTICE",
     "maxDaysOverdue": 45, "totalOverdue": 300.0, "holdCandidate": False, "holdReason": None,
     "invoices": [{"invoiceNumber": "AR-4", "dueDate": "2026-10-01", "daysOverdue": 45, "balance": 300.0}]},
]


def cfacts():
    return Facts(False, "3 customers", {"asOf": "2026-11-15", "customers": CUSTOMERS})


def test_stages():
    assert [col.stage_for(d) for d in (1, 30, 31, 60, 61, 200)] == ["REMINDER", "REMINDER", "SECOND_NOTICE", "SECOND_NOTICE",
                                                                    "FINAL_NOTICE", "FINAL_NOTICE"]


def test_collections_modes(ctx):
    proposal = {"summary": "x", "letters": [
        {"party_id": 7, "subject": "Final", "opening": "Please pay the $1,950.00 now.", "recommend_hold": False,
         "hold_reason": "They promised payment on Friday"},
        {"party_id": 11, "subject": "Reminder", "opening": "Friendly reminder of $86.50."},
        {"party_id": 12, "skip": True, "skip_reason": "Disputed invoice AR-4"},
        {"party_id": 999, "subject": "x", "opening": "x"}]}
    acts = {a.key: a for a in col.plan(ctx, cfacts(), proposal)}
    assert acts["letter-7"].mode == APPROVAL and acts["letter-7"].kind == "FINAL_NOTICE"
    assert acts["hold-7"].mode == APPROVAL and any("recommends against" in r for r in acts["hold-7"].reasons)
    assert acts["letter-11"].mode == AUTO and acts["letter-11"].kind == "REMINDER"
    assert acts["letter-12"].mode == SKIP and "Disputed" in acts["letter-12"].summary
    assert any("party 999" in r for a in acts.values() for r in a.reasons)
    body = acts["letter-11"].payload["body"]
    assert body.startswith("Dear Mia Rossi,") and "AR-3" in body and "Kind regards" in body


def test_amounts_not_on_the_statement_are_caught():
    c = CUSTOMERS[0]
    assert col.foreign_amounts("You owe $1,950.00 in total, $1200 of it since August.", c) == []
    assert col.foreign_amounts("You owe $2,000.", c) == ["$2,000"]


def test_ineligible_hold_recommendation_is_only_noted(ctx):
    proposal = {"summary": "x", "letters": [{"party_id": 11, "opening": "Hello.", "recommend_hold": True, "hold_reason": "Feels risky"}]}
    acts = col.plan(ctx, cfacts(), proposal)
    assert "hold-11" not in {a.key for a in acts}
    assert any("not eligible" in r for a in acts for r in a.reasons)


def test_no_proposal_uses_standard_wording(ctx):
    acts = {a.key: a for a in col.plan(ctx, cfacts(), None)}
    assert acts["letter-11"].mode == AUTO and col.FALLBACK_OPENING["REMINDER"] in acts["letter-11"].payload["body"]
    assert acts["hold-7"].mode == APPROVAL


def test_letter_edits(ctx):
    a = [x for x in col.plan(ctx, cfacts(), None) if x.key == "letter-7"][0]
    edited = col.apply_edits(a, {"subject": "Final notice", "body": "Dear Blue Ridge,\r\nPlease pay."})
    assert edited["body"] == "Dear Blue Ridge,\nPlease pay."
    with pytest.raises(EditError):
        col.apply_edits(a, {"subject": "", "body": "x"})
