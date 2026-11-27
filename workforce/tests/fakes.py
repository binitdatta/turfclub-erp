"""A small stateful fake of the ERP's /api/v1 endpoints the AI employees use, shaped like the real DTOs, that also
enforces the least-privilege write roles per service account - so the tests prove an employee cannot write outside
its job even if it tried. Dates are relative to the club's today, as the engine sees it."""
from __future__ import annotations

import copy
import re
from datetime import datetime, timedelta
from typing import Any
from zoneinfo import ZoneInfo

from workforce.platform.api import ApiError

WRITE_RIGHTS = {
    ("ai-replenisher", "PROCUREMENT", "/requisitions"),
    ("ai-collections", "CORE", "/parties/{id}/status"),
    ("ai-steward-aide", "RACING", "/races/{id}/entries/{id}/scratch"),
    ("ai-ap-clerk", "AP", "/invoices/{id}/status"),
    ("ai-reconciler", "TREASURY", "/reconciliations/{id}/matches"),
    ("ai-reconciler", "TREASURY", "/bank-transactions/{id}/post-to-gl"),
    ("ai-membership", "MEMBERSHIP", "/members/{id}/suspend"),
    # ai-licensing and ai-events: SVC_READ only
}

TODAY = datetime.now(ZoneInfo("America/Chicago")).date()


def day(n: int) -> str:
    return (TODAY + timedelta(days=n)).isoformat()


def pattern(path: str) -> str:
    return re.sub(r"/\d+", "/{id}", path)


BELOW_REORDER = [
    {"itemId": 3, "sku": "FEED-OATS-25", "description": "Oats 25 kg", "uom": "BAG", "category": "FEED",
     "onHand": 4, "reorderPoint": 10, "suggested": 16, "standardCost": 21.5},
    {"itemId": 8, "sku": "BEV-LAGER-KEG", "description": "Lager keg 50 l", "uom": "KEG", "category": "BEVERAGE",
     "onHand": 2, "reorderPoint": 6, "suggested": 8, "standardCost": 145.0},
    {"itemId": 12, "sku": "BED-STRAW", "description": "Straw bale", "uom": "BALE", "category": "BEDDING",
     "onHand": 30, "reorderPoint": 40, "suggested": 20, "standardCost": 6.0},
]

PARTIES = {
    395: {"id": 395, "type": "ORGANIZATION", "displayName": "AI Stores Replenisher (digital worker)", "externalRef": "AI-REPLENISHER",
          "email": "ai-replenisher@rstc.example", "phone": None, "status": "ACTIVE", "addresses": []},
    7: {"id": 7, "type": "ORGANIZATION", "displayName": "Blue Ridge Bloodstock LLC", "externalRef": "OWN-0001",
        "email": "office@blueridge.example", "phone": None, "status": "ACTIVE", "addresses": []},
    11: {"id": 11, "type": "PERSON", "displayName": "Mia Rossi", "externalRef": "MEM-0011",
         "email": "mia@example.com", "phone": None, "status": "ACTIVE", "addresses": []},
    12: {"id": 12, "type": "PERSON", "displayName": "Leo Grant", "externalRef": "MEM-0012",
         "email": "leo@example.com", "phone": None, "status": "ACTIVE", "addresses": []},
    31: {"id": 31, "type": "PERSON", "displayName": "Jade Rider", "externalRef": "JKY-0031",
         "email": "jade@example.com", "phone": None, "status": "ACTIVE", "addresses": []},
    32: {"id": 32, "type": "PERSON", "displayName": "Tom Trainer", "externalRef": "TRN-0032",
         "email": "tom@example.com", "phone": None, "status": "ACTIVE", "addresses": []},
    33: {"id": 33, "type": "PERSON", "displayName": "Sam Saddle", "externalRef": "JKY-0033",
         "email": "sam@example.com", "phone": None, "status": "ACTIVE", "addresses": []},
}

AGEING_ROWS = [
    {"invoiceId": 101, "invoiceNumber": "AR-2026-000101", "customerPartyId": 7, "customer": "Blue Ridge Bloodstock LLC",
     "sourceModule": "RACING", "sourceReference": "STABLING-AUG", "invoiceDate": "2026-07-20", "dueDate": "2026-08-05",
     "currency": "USD", "grossAmount": 1200.0, "received": 0, "balance": 1200.0, "daysOverdue": 102, "bucket": "90+"},
    {"invoiceId": 102, "invoiceNumber": "AR-2026-000102", "customerPartyId": 7, "customer": "Blue Ridge Bloodstock LLC",
     "sourceModule": "RACING", "sourceReference": "STABLING-SEP", "invoiceDate": "2026-08-20", "dueDate": "2026-09-05",
     "currency": "USD", "grossAmount": 750.0, "received": 0, "balance": 750.0, "daysOverdue": 71, "bucket": "61-90"},
    {"invoiceId": 103, "invoiceNumber": "AR-2026-000103", "customerPartyId": 11, "customer": "Mia Rossi",
     "sourceModule": "HOSPITALITY", "sourceReference": "BILL-5521", "invoiceDate": "2026-10-01", "dueDate": "2026-10-31",
     "currency": "USD", "grossAmount": 86.5, "received": 0, "balance": 86.5, "daysOverdue": 15, "bucket": "1-30"},
]

# --- racing (Nova, Lena)
MEETINGS = [{"id": 41, "meetingCode": f"RSTC-{day(2)}", "meetingDate": day(2), "venueCode": "RSTC", "venue": "Rollingstone Park",
             "status": "OPEN"}]
RACES = {501: {"id": 501, "meetingId": 41, "meetingCode": f"RSTC-{day(2)}", "meetingDate": day(2), "raceNo": 3,
               "raceName": "Prairie Sprint", "scheduledStart": f"{day(2)}T14:10:00", "distanceM": 1200, "surface": "TURF",
               "purseAmount": 25000.0, "status": "SCHEDULED", "officials": [], "results": [],
               "runners": [
                   {"entryId": 9001, "saddlecloth": 1, "draw": 4, "horseId": 21, "horse": "Copper Comet", "registrationNo": "H-21",
                    "jockeyPartyId": 31, "jockey": "Jade Rider", "trainerPartyId": 32, "trainer": "Tom Trainer",
                    "carriedWeightKg": 57.5, "status": "DECLARED", "versionNo": 3},
                   {"entryId": 9002, "saddlecloth": 2, "draw": 1, "horseId": 22, "horse": "Night Ledger", "registrationNo": "H-22",
                    "jockeyPartyId": 33, "jockey": "Sam Saddle", "trainerPartyId": 32, "trainer": "Tom Trainer",
                    "carriedWeightKg": 56.0, "status": "DECLARED", "versionNo": 1}]}}
PROBLEMS = {9001: [f"Copper Comet: under a medical (vet) withdrawal until {day(6)}"]}
LICENCES = [
    {"id": 701, "partyId": 33, "holder": "Sam Saddle", "licenseType": "JOCKEY", "licenseNo": "J-0033",
     "issuingAuthority": "State Racing Commission", "validFrom": day(-364), "validTo": day(1), "status": "ACTIVE"},
    {"id": 702, "partyId": 32, "holder": "Tom Trainer", "licenseType": "TRAINER", "licenseNo": "T-0032",
     "issuingAuthority": "State Racing Commission", "validFrom": day(-335), "validTo": day(30), "status": "ACTIVE"},
    {"id": 703, "partyId": 31, "holder": "Jade Rider", "licenseType": "JOCKEY", "licenseNo": "J-0031",
     "issuingAuthority": "State Racing Commission", "validFrom": day(-65), "validTo": day(300), "status": "ACTIVE"},
]

# --- accounts payable (Ava)
AP_INVOICES = [
    {"id": 801, "reference": "API-2026-000801", "invoiceNumber": "PF-1180", "supplierId": 1, "supplierCode": "SUP-PRAIRIE",
     "supplierName": "Prairie Feed & Bedding Co", "poNumber": "PO-2026-000014", "invoiceDate": day(-3), "dueDate": day(27),
     "currency": "USD", "grossAmount": 860.0, "balance": 860.0, "status": "DRAFT"},
    {"id": 802, "reference": "API-2026-000802", "invoiceNumber": "PF-1181", "supplierId": 1, "supplierCode": "SUP-PRAIRIE",
     "supplierName": "Prairie Feed & Bedding Co", "poNumber": "PO-2026-000015", "invoiceDate": day(-2), "dueDate": day(28),
     "currency": "USD", "grossAmount": 4200.0, "balance": 4200.0, "status": "DRAFT"},
    {"id": 803, "reference": "API-2026-000803", "invoiceNumber": "PF-1179", "supplierId": 1, "supplierCode": "SUP-PRAIRIE",
     "supplierName": "Prairie Feed & Bedding Co", "poNumber": "PO-2026-000013", "invoiceDate": day(-5), "dueDate": day(25),
     "currency": "USD", "grossAmount": 512.0, "balance": 512.0, "status": "DRAFT"},
    {"id": 790, "reference": "API-2026-000790", "invoiceNumber": "PF-1101", "supplierId": 1, "supplierCode": "SUP-PRAIRIE",
     "supplierName": "Prairie Feed & Bedding Co", "poNumber": "PO-2026-000009", "invoiceDate": day(-40), "dueDate": day(-10),
     "currency": "USD", "grossAmount": 845.0, "balance": 0, "status": "PAID"},
]


def _row(label, received, open_, mine, ok):
    return {"poLineId": 1, "label": label, "description": "Oats 25 kg", "receivedValue": received, "invoicedElsewhere": 0,
            "open": open_, "thisInvoice": mine, "limit": round(open_ * 1.02, 2), "variance": mine - open_, "ok": ok}


AP_MATCH = {
    801: {"linesTotal": 860.0, "lineCount": 2, "linesWithoutPo": 0, "ok": True, "problems": [],
          "rows": [_row("PO-2026-000014/1", 860.0, 860.0, 860.0, True)]},
    802: {"linesTotal": 4200.0, "lineCount": 1, "linesWithoutPo": 0, "ok": True, "problems": [],
          "rows": [_row("PO-2026-000015/1", 4200.0, 4200.0, 4200.0, True)]},
    803: {"linesTotal": 512.0, "lineCount": 1, "linesWithoutPo": 0, "ok": False,
          "problems": ["Line PO-2026-000013/1 is invoiced at 512.00 but only 430.00 has been received and not invoiced "
                       "(limit with tolerance 438.60)."],
          "rows": [_row("PO-2026-000013/1", 430.0, 430.0, 512.0, False)]},
}

# --- treasury (Theo)
RECONCILIATIONS = [{"id": 61, "bankAccountId": 2, "bankAccount": "First Prairie Bank ****4410", "currency": "USD",
                    "glAccount": "1010", "statementDate": day(-1), "status": "OPEN", "versionNo": 1,
                    "summary": {"opening": 50000.0, "matched": 0, "expectedClosing": 50000.0, "closing": 48722.5,
                                "difference": -1277.5, "glBalance": 48740.5, "outstanding": 0, "bookDifference": 18.0,
                                "unmatchedLines": 3}}]


def _cand(jl, journal, no, when, amount, src, ref):
    return {"journalLineId": jl, "journalId": journal, "journalNo": no, "journalDate": when, "sourceModule": src,
            "sourceReference": ref, "description": f"{src} {ref}", "amount": amount, "partyId": None}


UNMATCHED = [
    {"transactionId": 3001, "valueDate": day(-3), "bankReference": "CARD-SETTLE-1103", "description": "Card settlement",
     "amount": 1240.5, "status": "IMPORTED", "glReference": "BANK-3001",
     "candidates": [_cand(5001, 91, "JE-2026-000091", day(-3), 1240.5, "HOSPITALITY", "Z-REPORT-1103")]},
    {"transactionId": 3002, "valueDate": day(-2), "bankReference": "CHQ 4471", "description": "Cheque 4471",
     "amount": -2500.0, "status": "IMPORTED", "glReference": "BANK-3002",
     "candidates": [_cand(5002, 92, "JE-2026-000092", day(-4), -2500.0, "AP", "PAY-0441"),
                    _cand(5003, 93, "JE-2026-000093", day(-2), -2500.0, "PRIZE", "PRZ-0187")]},
    {"transactionId": 3003, "valueDate": day(-1), "bankReference": "FEE-NOV", "description": "Monthly account fee",
     "amount": -18.0, "status": "IMPORTED", "glReference": "BANK-3003", "candidates": []},
]

# --- membership (Iris)
EXPIRING = [{"id": 201, "memberNumber": "MBR-2019-0011", "partyId": 11, "name": "Mia Rossi", "email": "mia@example.com",
             "plan": "FULL", "planName": "Full Member", "annualFee": 1200.0, "currency": "USD", "joinedOn": "2019-03-01",
             "expiresOn": day(20), "status": "ACTIVE", "versionNo": 4}]
RENEWALS = [{"id": 301, "reference": "MBR-REN-2026-0042", "periodStart": day(-45), "periodEnd": day(320), "fee": 950.0,
             "status": "INVOICED",
             "member": {"id": 202, "memberNumber": "MBR-2021-0042", "partyId": 12, "name": "Leo Grant", "email": "leo@example.com",
                        "plan": "SOCIAL", "planName": "Social Member", "annualFee": 950.0, "currency": "USD",
                        "joinedOn": "2021-05-10", "expiresOn": day(320), "status": "ACTIVE", "versionNo": 7}}]
AR_BALANCES = {12: {"partyId": 12, "totalOpen": 950.0, "openInvoices": [
    {"id": 140, "invoiceNumber": "AR-2026-000140", "customerPartyId": 12, "customer": "Leo Grant", "sourceModule": "MEMBERSHIP",
     "sourceReference": "MBR-REN-2026-0042", "invoiceDate": day(-46), "dueDate": day(-40), "currency": "USD",
     "grossAmount": 950.0, "balance": 950.0, "status": "POSTED"}]}}

# --- hospitality (Felix)
EVENTS = [
    {"id": 71, "code": "EV-AUTUMN-DINNER", "title": "Members' Autumn Dinner", "outlet": "GRAND-HALL",
     "startAt": f"{day(2)}T19:00:00", "endAt": f"{day(2)}T23:00:00", "capacity": 120, "booked": 104, "placesLeft": 16,
     "price": 85.0, "status": "PUBLISHED"},
    {"id": 72, "code": "EV-JAZZ-LAWN", "title": "Jazz on the Lawn", "outlet": "LAWN-BAR",
     "startAt": f"{day(9)}T17:00:00", "endAt": f"{day(9)}T21:00:00", "capacity": 200, "booked": 40, "placesLeft": 160,
     "price": 35.0, "status": "PUBLISHED"},
]


class FakeErp:
    """The shared ERP state; FakeErp.client(client_id) is what Platform(api_factory=...) hands each AI employee."""

    def __init__(self):
        self.below_reorder = copy.deepcopy(BELOW_REORDER)
        self.parties = copy.deepcopy(PARTIES)
        self.ageing = copy.deepcopy(AGEING_ROWS)
        self.requisitions: list[dict] = []
        self.purchase_orders: list[dict] = []
        self.meetings = copy.deepcopy(MEETINGS)
        self.races = copy.deepcopy(RACES)
        self.problems = copy.deepcopy(PROBLEMS)
        self.licences = copy.deepcopy(LICENCES)
        self.ap_invoices = copy.deepcopy(AP_INVOICES)
        self.ap_match = copy.deepcopy(AP_MATCH)
        self.reconciliations = copy.deepcopy(RECONCILIATIONS)
        self.unmatched = copy.deepcopy(UNMATCHED)
        self.expiring = copy.deepcopy(EXPIRING)
        self.renewals = copy.deepcopy(RENEWALS)
        self.ar_balances = copy.deepcopy(AR_BALANCES)
        self.events = copy.deepcopy(EVENTS)
        self.calls: list[tuple[str, str, str, str, Any]] = []   # (client, method, module, path, params/body)
        self.down: set[str] = set()

    def client(self, client_id: str, secret: str = "") -> "FakeApi":
        return FakeApi(self, client_id)

    def posts(self, module: str | None = None) -> list[tuple]:
        return [c for c in self.calls if c[1] == "POST" and (module is None or c[2] == module)]

    def entry(self, entry_id: int) -> tuple[dict, dict]:
        for race in self.races.values():
            for r in race["runners"]:
                if r["entryId"] == entry_id:
                    return race, r
        raise ApiError("Race operations: not found.", 404)


class FakeApi:
    def __init__(self, erp: FakeErp, client_id: str):
        self.erp = erp
        self.client_id = client_id

    def get(self, module, path, params=None, request_id=None):
        params = {k: v for k, v in (params or {}).items() if v not in (None, "")}
        self.erp.calls.append((self.client_id, "GET", module, path, params))
        if module in self.erp.down:
            raise ApiError(f"The {module} service is not running or not reachable at http://localhost:0.")
        e = self.erp
        p = pattern(path)
        ids = [int(x) for x in re.findall(r"/(\d+)", path)]
        if (module, path) == ("INVENTORY", "/stock/below-reorder"):
            return copy.deepcopy(e.below_reorder)
        if (module, path) == ("INVENTORY", "/stock"):
            return [{"itemId": r["itemId"], "sku": r["sku"], "description": r["description"], "uom": r["uom"],
                     "category": r["category"], "locationId": 1, "locationCode": "MAIN-STORE", "quantity": r["onHand"],
                     "value": r["onHand"] * r["standardCost"]} for r in e.below_reorder]
        if (module, path) == ("PROCUREMENT", "/requisitions"):
            return [r for r in e.requisitions if not params.get("status") or r["status"] == params["status"]]
        if (module, path) == ("PROCUREMENT", "/purchase-orders"):
            return [x for x in e.purchase_orders if not params.get("status") or x["status"] == params["status"]]
        if (module, p) == ("PROCUREMENT", "/purchase-orders/{id}"):
            for x in e.purchase_orders:
                if x["id"] == ids[0]:
                    return x
            raise ApiError("Purchasing: not found.", 404)
        if (module, path) == ("PROCUREMENT", "/suppliers"):
            return [{"id": 1, "code": "SUP-PRAIRIE", "name": "Prairie Feed & Bedding Co", "paymentTermsDays": 30, "status": "ACTIVE"}]
        # racing
        if (module, path) == ("RACING", "/meetings"):
            return copy.deepcopy(e.meetings)
        if (module, p) == ("RACING", "/meetings/{id}/race-card"):
            meeting = next((m for m in e.meetings if m["id"] == ids[0]), None)
            if meeting is None:
                raise ApiError("Race operations: not found.", 404)
            races = [{**r, "runners": [{k: v for k, v in x.items() if k != "versionNo"} for x in r["runners"]]}
                     for r in e.races.values() if r["meetingId"] == ids[0]]
            return {"meeting": copy.deepcopy(meeting), "races": copy.deepcopy(races)}
        if (module, p) == ("RACING", "/races/{id}/runner-checks"):
            race = e.races[ids[0]]
            live = [r for r in race["runners"] if r["status"] in ("ENTERED", "DECLARED")]
            return {"raceId": race["id"], "race": f"R{race['raceNo']} {race['raceName']}", "meetingId": race["meetingId"],
                    "meetingCode": race["meetingCode"], "meetingDate": race["meetingDate"], "scheduledStart": race["scheduledStart"],
                    "raceStatus": race["status"], "scratchDeadline": race["scheduledStart"][:11] + "13:40:00",
                    "runners": [{**{k: r[k] for k in ("entryId", "saddlecloth", "horseId", "horse", "jockeyPartyId", "jockey",
                                                      "trainerPartyId", "trainer", "carriedWeightKg", "status", "versionNo")},
                                 "ok": not e.problems.get(r["entryId"]), "problems": list(e.problems.get(r["entryId"], []))}
                                for r in live]}
        if (module, p) == ("HORSE", "/horses/{id}"):
            return {"id": ids[0], "registeredName": "Copper Comet", "status": "ACTIVE", "medicalWithdrawal": {"until": day(6)}}
        # participants
        if (module, path) == ("PARTICIPANT", "/licences"):
            return [x for x in e.licences if not params.get("status") or x["status"] == params["status"]]
        if (module, p) == ("PARTICIPANT", "/participants/{id}"):
            party = e.parties[ids[0]]
            return {"partyId": ids[0], "name": party["displayName"], "partyType": "PERSON", "externalRef": party["externalRef"],
                    "status": "ACTIVE", "licences": [x for x in e.licences if x["partyId"] == ids[0]], "contracts": [],
                    "horsesInTraining": []}
        if (module, path) == ("PARTICIPANT", "/licences/check"):
            return {"partyId": params.get("partyId"), "licenseType": params.get("type"), "date": params.get("date"), "valid": True,
                    "licence": None}
        # core
        if (module, path) == ("CORE", "/parties"):
            q = (params.get("q") or "").lower()
            content = [x for x in e.parties.values() if q in x["displayName"].lower()]
            return {"content": content, "page": 0, "size": 25, "totalElements": len(content), "totalPages": 1}
        if module == "CORE" and path.startswith("/parties/"):
            pid = ids[0]
            if pid in e.parties:
                return copy.deepcopy(e.parties[pid])
            raise ApiError("Enterprise Core: not found.", 404)
        # accounts receivable
        if (module, path) == ("AR", "/ageing/rows"):
            mind = int(params.get("minDaysOverdue") or 0)
            return [r for r in e.ageing if r["daysOverdue"] >= mind]
        if (module, path) == ("AR", "/invoices"):
            pid = params.get("customerPartyId")
            return [{"id": r["invoiceId"], "invoiceNumber": r["invoiceNumber"], "customerPartyId": r["customerPartyId"],
                     "customer": r["customer"], "dueDate": r["dueDate"], "balance": r["balance"], "status": "POSTED"}
                    for r in e.ageing if pid is None or r["customerPartyId"] == int(pid)]
        if (module, p) == ("AR", "/customers/{id}/balance"):
            return copy.deepcopy(e.ar_balances.get(ids[0], {"partyId": ids[0], "totalOpen": 0, "openInvoices": []}))
        # accounts payable
        if (module, path) == ("AP", "/invoices"):
            return [copy.deepcopy(i) for i in e.ap_invoices
                    if (not params.get("status") or i["status"] == params["status"])
                    and (not params.get("supplierId") or i["supplierId"] == int(params["supplierId"]))]
        if (module, p) == ("AP", "/invoices/{id}/match"):
            return self._ap_match(ids[0])
        if (module, p) == ("AP", "/invoices/{id}"):
            return copy.deepcopy(next(i for i in e.ap_invoices if i["id"] == ids[0]))
        # treasury
        if (module, path) == ("TREASURY", "/reconciliations"):
            return copy.deepcopy(e.reconciliations)
        if (module, p) == ("TREASURY", "/reconciliations/{id}/worklist"):
            rec = next(r for r in e.reconciliations if r["id"] == ids[0])
            return {"reconciliation": copy.deepcopy(rec), "unmatched": copy.deepcopy(e.unmatched)}
        if (module, p) == ("TREASURY", "/bank-accounts/{id}/transactions"):
            return []
        if (module, p) == ("GL", "/journals/{id}"):
            return {"id": ids[0], "journalNo": f"JE-2026-{ids[0]:06d}", "lines": []}
        # membership
        if (module, path) == ("MEMBERSHIP", "/members/standing"):
            return {"partyId": params.get("partyId"), "member": params.get("partyId") == 11, "goodStanding": True, "reasons": []}
        if (module, path) == ("MEMBERSHIP", "/members/expiring"):
            return copy.deepcopy(e.expiring)
        if (module, path) == ("MEMBERSHIP", "/renewals"):
            return [copy.deepcopy(r) for r in e.renewals if not params.get("status") or r["status"] == params["status"]]
        if (module, p) == ("MEMBERSHIP", "/members/{id}"):
            m = next((x for x in e.expiring if x["id"] == ids[0]), None) or next(
                (r["member"] for r in e.renewals if r["member"]["id"] == ids[0]), None)
            if m is None:
                raise ApiError("Club membership: not found.", 404)
            return {"member": copy.deepcopy(m), "dependents": [], "renewals": []}
        if module == "PRIZE" and path.endswith("/awards"):
            return []
        # hospitality
        if (module, path) == ("HOSPITALITY", "/events"):
            return copy.deepcopy(e.events)
        if (module, path) == ("HOSPITALITY", "/reservations"):
            return [{"id": 1, "outlet": "BRASSERIE", "table": "T4", "start": f"{params.get('date')}T19:30:00",
                     "end": f"{params.get('date')}T21:30:00", "partySize": 4, "bookedFor": "Grant", "status": "BOOKED"},
                    {"id": 2, "outlet": "BRASSERIE", "table": "T7", "start": f"{params.get('date')}T20:00:00",
                     "end": f"{params.get('date')}T22:00:00", "partySize": 2, "bookedFor": "Rossi", "status": "BOOKED"}]
        if (module, path) == ("HOSPITALITY", "/outlets"):
            return []
        raise ApiError(f"FakeErp has no GET {module} {path}", 404)

    def _ap_match(self, iid: int) -> dict:
        inv = next(i for i in self.erp.ap_invoices if i["id"] == iid)
        m = self.erp.ap_match[iid]
        return {"invoiceId": iid, "reference": inv["reference"], "invoiceNumber": inv["invoiceNumber"], "supplierId": inv["supplierId"],
                "supplierCode": inv["supplierCode"], "supplierName": inv["supplierName"], "supplierPartyId": 50,
                "supplierEmail": "accounts@prairiefeed.example", "poNumber": inv["poNumber"], "invoiceDate": inv["invoiceDate"],
                "dueDate": inv["dueDate"], "currency": inv["currency"], "grossAmount": inv["grossAmount"],
                "linesTotal": m["linesTotal"], "lineCount": m["lineCount"], "linesWithoutPo": m["linesWithoutPo"],
                "status": inv["status"], "versionNo": 2, "createdBy": "accountant", "ok": m["ok"], "problems": list(m["problems"]),
                "rows": copy.deepcopy(m["rows"])}

    def post(self, module, path, body, request_id=None):
        self.erp.calls.append((self.client_id, "POST", module, path, copy.deepcopy(body)))
        p = pattern(path)
        if (self.client_id, module, p) not in WRITE_RIGHTS:
            raise ApiError(f"{module} refused {self.client_id} (HTTP 403). The service account does not have the Keycloak role "
                           f"this needs.", 403)
        e = self.erp
        ids = [int(x) for x in re.findall(r"/(\d+)", path)]
        if (module, path) == ("PROCUREMENT", "/requisitions"):
            rid = len(e.requisitions) + 52
            req = {"id": rid, "requisitionNo": f"REQ-2026-{rid:06d}", "status": "SUBMITTED", "requesterPartyId": body["requesterPartyId"],
                   "createdBy": f"service-account-{self.client_id}",
                   "lines": [{"itemId": l["itemId"], "quantity": l["quantity"], "estimatedUnitCost": l["estimatedUnitCost"]}
                             for l in body["lines"]]}
            e.requisitions.append(req)
            return copy.deepcopy(req)
        if module == "CORE" and p == "/parties/{id}/status":
            e.parties[ids[0]]["status"] = body["status"]
            return copy.deepcopy(e.parties[ids[0]])
        if p == "/races/{id}/entries/{id}/scratch":
            _, runner = e.entry(ids[1])
            runner["status"] = "SCRATCHED"
            return {**{k: runner[k] for k in ("entryId", "saddlecloth", "horseId", "horse", "status", "versionNo")}, "ok": True,
                    "problems": []}
        if p == "/invoices/{id}/status":
            if not self.erp.ap_match[ids[0]]["ok"]:
                raise ApiError("Accounts Payable: the three-way match fails.", 409)
            inv = next(i for i in e.ap_invoices if i["id"] == ids[0])
            inv["status"] = "APPROVED"
            return self._ap_match(ids[0])
        if p == "/reconciliations/{id}/matches":
            tx = next(t for t in e.unmatched if t["transactionId"] == body["bankTransactionId"])
            jl = next(c for c in tx["candidates"] if c["journalLineId"] == body["journalLineId"])
            e.unmatched.remove(tx)
            return {"reconciliationId": ids[0], "transactionId": tx["transactionId"], "bankReference": tx["bankReference"],
                    "journalLineId": jl["journalLineId"], "journalNo": jl["journalNo"], "matchedAmount": tx["amount"], "summary": {}}
        if p == "/bank-transactions/{id}/post-to-gl":
            tx = next(t for t in e.unmatched if t["transactionId"] == ids[0])
            return {"transactionId": tx["transactionId"], "bankReference": tx["bankReference"], "amount": tx["amount"],
                    "eventType": "BANK_CHARGE" if tx["amount"] < 0 else "BANK_INTEREST", "glReference": tx["glReference"]}
        if p == "/members/{id}/suspend":
            m = next(r["member"] for r in e.renewals if r["member"]["id"] == ids[0])
            m["status"] = "SUSPENDED"
            return copy.deepcopy(m)
        raise ApiError(f"FakeErp has no POST {module} {path}", 404)
