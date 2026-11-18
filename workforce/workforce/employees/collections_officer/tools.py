"""Read tools of the AI Collections Officer (service account ai-collections: SVC_READ + SVC_ACCOUNT_HOLD)."""
from __future__ import annotations

from ...platform.tools import ID, ToolContext, Toolbox, ToolInputError, as_int

TOOLS = Toolbox("collections")


@TOOLS.tool("customer_invoices", "AR", "Every receivables invoice of a customer (newest first, up to 200) with balance, "
            "due date and status - including paid ones, to see the payment pattern.", {"party_id": ID}, ("party_id",))
def customer_invoices(ctx: ToolContext, party_id):
    rows = ctx.get("AR", "/invoices", customerPartyId=as_int(party_id, "party_id", True))
    return [{k: v for k, v in i.items() if k not in ("lines", "receipts")} for i in rows]


@TOOLS.tool("invoice_details", "AR", "One receivables invoice with its lines (what was charged) and receipts (what was "
            "paid, returned cheques).", {"invoice_id": ID}, ("invoice_id",))
def invoice_details(ctx: ToolContext, invoice_id):
    return ctx.get("AR", f"/invoices/{as_int(invoice_id, 'invoice_id', True)}")


@TOOLS.tool("party_details", "CORE", "A customer in the party register: name, type (person / organisation), e-mail, "
            "phone, status (ACTIVE / BLOCKED) and addresses.", {"party_id": ID}, ("party_id",))
def party_details(ctx: ToolContext, party_id):
    return ctx.get("CORE", f"/parties/{as_int(party_id, 'party_id', True)}")


@TOOLS.tool("member_standing", "MEMBERSHIP", "Whether the customer is a club member in good standing (by their party id), "
            "with the reasons if not. A member gets a warmer tone.", {"party_id": ID}, ("party_id",))
def member_standing(ctx: ToolContext, party_id):
    return ctx.get("MEMBERSHIP", "/members/standing", partyId=as_int(party_id, "party_id", True))


@TOOLS.tool("prize_money", "PRIZE", "Prize money awarded to the customer as an owner, trainer or jockey, with status - "
            "unpaid prize money could be offset against what they owe (mention it, never promise it).",
            {"party_id": ID}, ("party_id",))
def prize_money(ctx: ToolContext, party_id):
    return ctx.get("PRIZE", f"/parties/{as_int(party_id, 'party_id', True)}/awards")


@TOOLS.tool("letters_sent", "AR", "Collections letters this AI employee already sent to the customer (newest first).",
            {"party_id": ID}, ("party_id",))
def letters_sent(ctx: ToolContext, party_id):
    pid = as_int(party_id, "party_id", True)
    if pid is None:
        raise ToolInputError("party_id is required")
    rows = ctx.db.query("SELECT created_at, kind, subject, amount, channel FROM document WHERE employee_code = %s AND party_id = %s "
                        "ORDER BY id DESC LIMIT 20", (ctx.employee_code, pid))
    return [{"sentAt": r["created_at"].isoformat(timespec="minutes"), "kind": r["kind"], "subject": r["subject"],
             "amount": float(r["amount"]) if r["amount"] is not None else None, "channel": r["channel"]} for r in rows]
