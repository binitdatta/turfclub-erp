"""Read tools of the AI Accounts Payable Clerk (service account ai-ap-clerk: SVC_READ + SVC_AP_INVOICE_STATUS)."""
from __future__ import annotations

from ...platform.tools import ID, ToolContext, Toolbox, as_int

TOOLS = Toolbox("ap_clerk")


@TOOLS.tool("invoice_details", "AP", "A supplier invoice with its lines (PO line, GL account, amount, tax), payments and "
            "balance.", {"invoice_id": ID}, ("invoice_id",))
def invoice_details(ctx: ToolContext, invoice_id):
    return ctx.get("AP", f"/invoices/{as_int(invoice_id, 'invoice_id', True)}")


@TOOLS.tool("invoice_match", "AP", "The three-way match of a supplier invoice exactly as the ERP checks it on approval: "
            "lines total against the gross, and per PO line what was received, invoiced elsewhere, open and charged here.",
            {"invoice_id": ID}, ("invoice_id",))
def invoice_match(ctx: ToolContext, invoice_id):
    return ctx.get("AP", f"/invoices/{as_int(invoice_id, 'invoice_id', True)}/match")


@TOOLS.tool("supplier_invoices", "AP", "The supplier's invoices (newest first, up to 200) with status and balance - to spot "
            "duplicates and the usual amounts.", {"supplier_id": ID}, ("supplier_id",))
def supplier_invoices(ctx: ToolContext, supplier_id):
    rows = ctx.get("AP", "/invoices", supplierId=as_int(supplier_id, "supplier_id", True)) or []
    return [{k: v for k, v in r.items() if k not in ("lines", "payments")} for r in rows]


@TOOLS.tool("supplier_orders", "PROCUREMENT", "The supplier's purchase orders (newest first) with status and total.",
            {"supplier_id": ID}, ("supplier_id",))
def supplier_orders(ctx: ToolContext, supplier_id):
    return ctx.get("PROCUREMENT", "/purchase-orders", supplierId=as_int(supplier_id, "supplier_id", True))


@TOOLS.tool("purchase_order", "PROCUREMENT", "One purchase order with its lines (ordered, received and outstanding "
            "quantities and prices).", {"purchase_order_id": ID}, ("purchase_order_id",))
def purchase_order(ctx: ToolContext, purchase_order_id):
    return ctx.get("PROCUREMENT", f"/purchase-orders/{as_int(purchase_order_id, 'purchase_order_id', True)}")
