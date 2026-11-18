"""A small stateful fake of the ERP's /api/v1 endpoints the AI employees use, shaped like the real DTOs, that also
enforces the least-privilege write roles per service account - so the tests prove an employee cannot write outside
its job even if it tried."""
from __future__ import annotations

import copy
from typing import Any

from workforce.platform.api import ApiError

WRITE_RIGHTS = {
    ("ai-replenisher", "PROCUREMENT", "/requisitions"),
    ("ai-collections", "CORE", "/parties/{id}/status"),
}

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


class FakeErp:
    """The shared ERP state; FakeErp.client(client_id) is what Platform(api_factory=...) hands each AI employee."""

    def __init__(self):
        self.below_reorder = copy.deepcopy(BELOW_REORDER)
        self.parties = copy.deepcopy(PARTIES)
        self.ageing = copy.deepcopy(AGEING_ROWS)
        self.requisitions: list[dict] = []
        self.purchase_orders: list[dict] = []
        self.calls: list[tuple[str, str, str, str, Any]] = []   # (client, method, module, path, params/body)
        self.down: set[str] = set()

    def client(self, client_id: str, secret: str = "") -> "FakeApi":
        return FakeApi(self, client_id)

    def posts(self, module: str | None = None) -> list[tuple]:
        return [c for c in self.calls if c[1] == "POST" and (module is None or c[2] == module)]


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
        if (module, path) == ("INVENTORY", "/stock/below-reorder"):
            return copy.deepcopy(e.below_reorder)
        if (module, path) == ("INVENTORY", "/stock"):
            return [{"itemId": r["itemId"], "sku": r["sku"], "description": r["description"], "uom": r["uom"],
                     "category": r["category"], "locationId": 1, "locationCode": "MAIN-STORE", "quantity": r["onHand"],
                     "value": r["onHand"] * r["standardCost"]} for r in e.below_reorder]
        if (module, path) == ("PROCUREMENT", "/requisitions"):
            return [r for r in e.requisitions if not params.get("status") or r["status"] == params["status"]]
        if (module, path) == ("PROCUREMENT", "/purchase-orders"):
            return [p for p in e.purchase_orders if not params.get("status") or p["status"] == params["status"]]
        if module == "PROCUREMENT" and path.startswith("/purchase-orders/"):
            pid = int(path.rsplit("/", 1)[1])
            for p in e.purchase_orders:
                if p["id"] == pid:
                    return p
            raise ApiError("Purchasing: not found.", 404)
        if (module, path) == ("PROCUREMENT", "/suppliers"):
            return [{"id": 1, "code": "SUP-PRAIRIE", "name": "Prairie Feed & Bedding Co", "paymentTermsDays": 30, "status": "ACTIVE"}]
        if (module, path) == ("RACING", "/meetings"):
            return [{"id": 41, "meetingCode": "RSTC-2026-11-21", "meetingDate": "2026-11-21", "venueCode": "RSTC",
                     "venue": "Rollingstone Park", "status": "SCHEDULED"}]
        if (module, path) == ("HOSPITALITY", "/events"):
            return []
        if (module, path) == ("CORE", "/parties"):
            q = (params.get("q") or "").lower()
            content = [p for p in e.parties.values() if q in p["displayName"].lower()]
            return {"content": content, "page": 0, "size": 25, "totalElements": len(content), "totalPages": 1}
        if module == "CORE" and path.startswith("/parties/"):
            pid = int(path.split("/")[2])
            if pid in e.parties:
                return copy.deepcopy(e.parties[pid])
            raise ApiError("Enterprise Core: not found.", 404)
        if (module, path) == ("AR", "/ageing/rows"):
            mind = int(params.get("minDaysOverdue") or 0)
            return [r for r in e.ageing if r["daysOverdue"] >= mind]
        if (module, path) == ("AR", "/invoices"):
            pid = params.get("customerPartyId")
            return [{"id": r["invoiceId"], "invoiceNumber": r["invoiceNumber"], "customerPartyId": r["customerPartyId"],
                     "customer": r["customer"], "dueDate": r["dueDate"], "balance": r["balance"], "status": "POSTED"}
                    for r in e.ageing if pid is None or r["customerPartyId"] == int(pid)]
        if (module, path) == ("MEMBERSHIP", "/members/standing"):
            return {"partyId": params.get("partyId"), "member": params.get("partyId") == 11, "goodStanding": True, "reasons": []}
        if module == "PRIZE" and path.endswith("/awards"):
            return []
        raise ApiError(f"FakeErp has no GET {module} {path}", 404)

    def post(self, module, path, body, request_id=None):
        self.erp.calls.append((self.client_id, "POST", module, path, copy.deepcopy(body)))
        pattern = "/parties/{id}/status" if path.startswith("/parties/") and path.endswith("/status") else path
        if (self.client_id, module, pattern) not in WRITE_RIGHTS:
            raise ApiError(f"{module} refused {self.client_id} (HTTP 403). The service account does not have the Keycloak role "
                           f"this needs.", 403)
        e = self.erp
        if (module, path) == ("PROCUREMENT", "/requisitions"):
            rid = len(e.requisitions) + 52
            req = {"id": rid, "requisitionNo": f"REQ-2026-{rid:06d}", "status": "SUBMITTED", "requesterPartyId": body["requesterPartyId"],
                   "createdBy": f"service-account-{self.client_id}",
                   "lines": [{"itemId": l["itemId"], "quantity": l["quantity"], "estimatedUnitCost": l["estimatedUnitCost"]}
                             for l in body["lines"]]}
            e.requisitions.append(req)
            return copy.deepcopy(req)
        if module == "CORE" and pattern == "/parties/{id}/status":
            pid = int(path.split("/")[2])
            e.parties[pid]["status"] = body["status"]
            return copy.deepcopy(e.parties[pid])
        raise ApiError(f"FakeErp has no POST {module} {path}", 404)
