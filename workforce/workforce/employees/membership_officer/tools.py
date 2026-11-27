"""Read tools of the AI Membership Officer (service account ai-membership: SVC_READ + SVC_MEMBER_SUSPEND)."""
from __future__ import annotations

from ...platform.tools import ID, ToolContext, Toolbox, ToolInputError, as_int

TOOLS = Toolbox("membership")


@TOOLS.tool("member_details", "MEMBERSHIP", "A club member: plan, joined and expiry dates, status, dependents and every "
            "renewal (period, fee, status).", {"member_id": ID}, ("member_id",))
def member_details(ctx: ToolContext, member_id):
    return ctx.get("MEMBERSHIP", f"/members/{as_int(member_id, 'member_id', True)}")


@TOOLS.tool("membership_plans", "MEMBERSHIP", "The membership plans with their annual fee and guest allowance.", {}, ())
def membership_plans(ctx: ToolContext):
    return ctx.get("MEMBERSHIP", "/plans")


@TOOLS.tool("customer_balance", "AR", "What the member owes the club: every open receivables invoice (membership fees, "
            "hospitality, stabling) with balance and due date.", {"party_id": ID}, ("party_id",))
def customer_balance(ctx: ToolContext, party_id):
    return ctx.get("AR", f"/customers/{as_int(party_id, 'party_id', True)}/balance")


@TOOLS.tool("customer_invoices", "AR", "Every receivables invoice of the member (newest first, up to 200), paid ones too - "
            "to see how they usually pay.", {"party_id": ID}, ("party_id",))
def customer_invoices(ctx: ToolContext, party_id):
    rows = ctx.get("AR", "/invoices", customerPartyId=as_int(party_id, "party_id", True)) or []
    return [{k: v for k, v in i.items() if k not in ("lines", "receipts")} for i in rows]


@TOOLS.tool("letters_sent", "MEMBERSHIP", "Messages this AI employee already sent to the member (newest first).",
            {"party_id": ID}, ("party_id",))
def letters_sent(ctx: ToolContext, party_id):
    pid = as_int(party_id, "party_id", True)
    if pid is None:
        raise ToolInputError("party_id is required")
    rows = ctx.db.query("SELECT created_at, kind, subject, channel FROM document WHERE employee_code = %s AND party_id = %s "
                        "ORDER BY id DESC LIMIT 20", (ctx.employee_code, pid))
    return [{"sentAt": r["created_at"].isoformat(timespec="minutes"), "kind": r["kind"], "subject": r["subject"],
             "channel": r["channel"]} for r in rows]
