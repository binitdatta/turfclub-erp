"""Read tools of the AI Stores Replenisher (service account ai-replenisher: SVC_READ + SVC_REQUISITION_CREATE)."""
from __future__ import annotations

from datetime import date, datetime, timedelta

from ...platform.tools import ID, ToolContext, Toolbox, as_int, matches, s

TOOLS = Toolbox("replenisher")

OPEN_PO_STATUSES = ("DRAFT", "APPROVED", "SENT", "PART_RECEIVED")
OPEN_REQ_STATUSES = ("DRAFT", "SUBMITTED", "APPROVED")


@TOOLS.tool("stock_on_hand", "INVENTORY",
            "Quantity and value on hand of an item at every stock location. Use it to see where the stock sits.",
            {"item": s("string", "SKU or description fragment")}, ("item",))
def stock_on_hand(ctx: ToolContext, item):
    return [r for r in ctx.get("INVENTORY", "/stock") if matches(item, r.get("sku"), r.get("description"))]


@TOOLS.tool("item_details", "INVENTORY", "One stock item by id: SKU, description, category, unit, standard cost, reorder "
            "point, active flag.", {"item_id": ID}, ("item_id",))
def item_details(ctx: ToolContext, item_id):
    return ctx.get("INVENTORY", f"/items/{as_int(item_id, 'item_id', True)}")


@TOOLS.tool("price_history", "PROCUREMENT",
            "What the club recently paid for an item: the unit price, supplier and date on the latest purchase orders "
            "that contain it (newest first). Use it to set a realistic estimated unit cost.",
            {"sku": s("string", "The item's SKU"), "orders_to_scan": s("integer", "How many recent purchase orders to "
                                                                        "scan (default 25, max 60)")}, ("sku",))
def price_history(ctx: ToolContext, sku, orders_to_scan=25):
    limit = max(1, min(as_int(orders_to_scan, "orders_to_scan") or 25, 60))
    found = []
    for po in ctx.get("PROCUREMENT", "/purchase-orders")[:limit]:
        detail = ctx.get("PROCUREMENT", f"/purchase-orders/{po['id']}")
        for line in detail.get("lines") or []:
            if str(line.get("sku", "")).upper() == str(sku).strip().upper():
                found.append({"poNumber": detail.get("poNumber"), "orderedOn": detail.get("orderedOn"),
                              "supplier": detail.get("supplierName"), "status": detail.get("status"),
                              "orderedQty": line.get("orderedQty"), "unitPrice": line.get("unitPrice")})
    return {"sku": sku, "ordersScanned": limit, "purchases": found}


@TOOLS.tool("list_suppliers", "PROCUREMENT", "Suppliers with code, payment terms and status. Optional text filter.",
            {"query": s("string", "Filter on supplier code or name")})
def list_suppliers(ctx: ToolContext, query=None):
    return [x for x in ctx.get("PROCUREMENT", "/suppliers") if matches(query, x.get("code"), x.get("name"))]


@TOOLS.tool("open_requisitions", "PROCUREMENT",
            "Requisitions not yet ordered (DRAFT, SUBMITTED, APPROVED) with their lines - what is already being requested.")
def open_requisitions(ctx: ToolContext):
    out = []
    for status in OPEN_REQ_STATUSES:
        out.extend(ctx.get("PROCUREMENT", "/requisitions", status=status))
    return out


@TOOLS.tool("upcoming_race_meetings", "RACING",
            "Race meetings in the next days (default 21) - racedays drive bar, kitchen and stable consumption.",
            {"days": s("integer", "How many days ahead (1-60, default 21)")})
def upcoming_race_meetings(ctx: ToolContext, days=21):
    n = max(1, min(as_int(days, "days") or 21, 60))
    return ctx.get("RACING", "/meetings", **{"from": ctx.today.isoformat(), "to": (ctx.today + timedelta(days=n)).isoformat()})


@TOOLS.tool("upcoming_club_events", "HOSPITALITY",
            "Club events (functions, dinners) starting in the next days (default 21) with places booked.",
            {"days": s("integer", "How many days ahead (1-60, default 21)")})
def upcoming_club_events(ctx: ToolContext, days=21):
    n = max(1, min(as_int(days, "days") or 21, 60))
    end = ctx.today + timedelta(days=n)
    out = []
    for e in ctx.get("HOSPITALITY", "/events"):
        start = _day(e.get("startAt"))
        if start is not None and ctx.today <= start <= end:
            out.append(e)
    return out


def _day(value) -> date | None:
    if not value:
        return None
    try:
        return datetime.fromisoformat(str(value)).date()
    except ValueError:
        try:
            return date.fromisoformat(str(value)[:10])
        except ValueError:
            return None
