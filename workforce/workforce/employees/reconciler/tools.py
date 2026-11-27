"""Read tools of the AI Treasury Reconciler (service account ai-reconciler: SVC_READ + SVC_BANK_RECON)."""
from __future__ import annotations

from ...platform.tools import ID, ToolContext, Toolbox, as_int, upper

TOOLS = Toolbox("reconciler")


@TOOLS.tool("reconciliation_worklist", "TREASURY", "An open bank reconciliation: summary (opening, matched, closing, "
            "difference, GL balance) and every unmatched statement line with the GL lines that could match it.",
            {"reconciliation_id": ID}, ("reconciliation_id",))
def reconciliation_worklist(ctx: ToolContext, reconciliation_id):
    return ctx.get("TREASURY", f"/reconciliations/{as_int(reconciliation_id, 'reconciliation_id', True)}/worklist")


@TOOLS.tool("bank_transactions", "TREASURY", "Statement lines of a bank account (newest first, up to 200), optionally by "
            "status IMPORTED / MATCHED / RECONCILED - to see recurring charges and earlier months.",
            {"bank_account_id": ID, "status": {"type": "string", "enum": ["IMPORTED", "MATCHED", "RECONCILED"]}},
            ("bank_account_id",))
def bank_transactions(ctx: ToolContext, bank_account_id, status=None):
    return ctx.get("TREASURY", f"/bank-accounts/{as_int(bank_account_id, 'bank_account_id', True)}/transactions", status=upper(status))


@TOOLS.tool("gl_journal", "GL", "A GL journal with all its lines (accounts, debits, credits, party) - what a candidate GL "
            "line belongs to.", {"journal_id": ID}, ("journal_id",))
def gl_journal(ctx: ToolContext, journal_id):
    return ctx.get("GL", f"/journals/{as_int(journal_id, 'journal_id', True)}")


@TOOLS.tool("party_details", "CORE", "A customer or supplier in the party register (name, type, status).",
            {"party_id": ID}, ("party_id",))
def party_details(ctx: ToolContext, party_id):
    return ctx.get("CORE", f"/parties/{as_int(party_id, 'party_id', True)}")


@TOOLS.tool("cash_position", "TREASURY", "Book balance of every bank account and the total.", {}, ())
def cash_position(ctx: ToolContext):
    return ctx.get("TREASURY", "/cash-position")
