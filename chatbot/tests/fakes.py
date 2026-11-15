"""Fake ERP API with a little seed data shaped like the real /api/v1 DTOs."""
from __future__ import annotations

from turfbot.integration.api import ApiError

INVOICES = [
    {"id": 1, "reference": "AP-1", "invoiceNumber": "PF-1001", "supplierId": 1, "supplierCode": "SUP-PRAIRIE",
     "supplierName": "Prairie Feed & Bedding Co", "poNumber": "PO-2026-000001", "invoiceDate": "2026-09-20",
     "dueDate": "2026-10-20", "currency": "USD", "grossAmount": 1250.00, "balance": 1250.00, "status": "POSTED", "lines": [], "payments": []},
    {"id": 2, "reference": "AP-2", "invoiceNumber": "PF-1002", "supplierId": 1, "supplierCode": "SUP-PRAIRIE",
     "supplierName": "Prairie Feed & Bedding Co", "poNumber": None, "invoiceDate": "2026-10-10",
     "dueDate": "2026-11-09", "currency": "USD", "grossAmount": 800.00, "balance": 300.00, "status": "PART_PAID", "lines": [], "payments": []},
    {"id": 3, "reference": "AP-3", "invoiceNumber": "PF-0999", "supplierId": 1, "supplierCode": "SUP-PRAIRIE",
     "supplierName": "Prairie Feed & Bedding Co", "poNumber": None, "invoiceDate": "2026-08-01",
     "dueDate": "2026-08-31", "currency": "USD", "grossAmount": 400.00, "balance": 0, "status": "PAID", "lines": [], "payments": []},
    {"id": 4, "reference": "AP-4", "invoiceNumber": "LB-88412", "supplierId": 2, "supplierCode": "LAKESHORE",
     "supplierName": "Lakeshore Beverages", "poNumber": None, "invoiceDate": "2026-10-01",
     "dueDate": "2026-10-31", "currency": "USD", "grossAmount": 450.00, "balance": 450.00, "status": "DRAFT", "lines": [], "payments": []},
]

PARTIES = [
    {"id": 7, "type": "ORGANIZATION", "displayName": "Blue Ridge Bloodstock LLC", "externalRef": "OWN-0001",
     "email": "office@blueridge.example", "phone": None, "status": "ACTIVE", "addresses": []},
    {"id": 9, "type": "ORGANIZATION", "displayName": "Prairie Feed & Bedding Co", "externalRef": "SUP-0001",
     "email": None, "phone": None, "status": "ACTIVE", "addresses": []},
    {"id": 11, "type": "PERSON", "displayName": "Blue Moon Stables", "externalRef": "OWN-0007",
     "email": None, "phone": None, "status": "ACTIVE", "addresses": []},
]

AUDIT = [{"id": 501, "eventTime": "2026-10-20T14:03:11", "schema": "enterprise_core", "table": "party_address", "recordId": 31,
          "action": "UPDATE", "actor": "coreadmin", "requestId": "abc",
          "changes": [{"field": "line1", "before": "12 Old Barn Rd", "after": "88 Ridge View Way"}]}]

REORDER = [{"itemId": 3, "sku": "FEED-OATS-25", "description": "Oats 25 kg", "uom": "BAG", "category": "FEED",
            "onHand": 4, "reorderPoint": 10, "suggested": 16, "standardCost": 21.5}]


class FakeApi:
    def __init__(self, fail_modules=()):
        self.calls: list[tuple[str, str, dict]] = []
        self.fail_modules = set(fail_modules)

    def get(self, module, path, params=None, request_id=None):
        params = {k: v for k, v in (params or {}).items() if v not in (None, "")}
        self.calls.append((module, path, params))
        if module in self.fail_modules:
            raise ApiError(f"The {module} service is not running or not reachable at http://localhost:0.")
        if (module, path) == ("AP", "/invoices"):
            return [i for i in INVOICES if not params.get("status") or i["status"] == params["status"]]
        if (module, path) == ("CORE", "/parties"):
            q = (params.get("q") or "").lower()
            content = [p for p in PARTIES if q in p["displayName"].lower() or q in (p["externalRef"] or "").lower()]
            return {"content": content, "page": 0, "size": 25, "totalElements": len(content), "totalPages": 1}
        if module == "CORE" and path.startswith("/parties/") and path.endswith("/audit"):
            return AUDIT
        if module == "CORE" and path.startswith("/parties/"):
            pid = int(path.split("/")[2])
            for p in PARTIES:
                if p["id"] == pid:
                    return p
            raise ApiError("Enterprise Core: not found.", 404)
        if (module, path) == ("INVENTORY", "/stock/below-reorder"):
            return REORDER
        if (module, path) == ("INVENTORY", "/items"):
            return [{"id": i, "sku": f"SKU-{i:04d}", "description": f"Item {i}", "category": "FEED", "glClass": "FEED",
                     "uom": "EA", "standardCost": 1.0, "reorderPoint": 5, "active": True} for i in range(1, 501)]
        if (module, path) == ("RACING", "/meetings"):
            return [{"id": 1, "meetingCode": "MAIN-20261107", "meetingDate": "2026-11-07", "venueCode": "MAIN",
                     "venue": "Rollingstone Park", "status": "SCHEDULED"}] if params.get("from", "") <= "2026-11-07" <= params.get("to", "9") else []
        if module == "RACING" and path.endswith("/race-card"):
            return {"meeting": {"id": 1, "meetingCode": "MAIN-20261107", "meetingDate": "2026-11-07"},
                    "races": [{"id": 1, "raceNo": 1, "raceName": "Prairie Feed Maiden Plate", "runners": [
                        {"saddlecloth": 1, "horse": "Midnight Gallop", "jockey": "J. Rivera", "trainer": "T. Okafor"}]}]}
        raise ApiError(f"{module}: not found ({path}).", 404)
