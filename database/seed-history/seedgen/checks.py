"""Pre-flight check, state between phases, waiting for the relays, and the summary report."""
import json
import os
import sys
import time
from datetime import date

STATE = os.path.join(os.path.dirname(os.path.dirname(os.path.abspath(__file__))), ".seed-history-state.json")


def require_fresh(db, force):
    horses = db.one("SELECT COUNT(*) FROM horse_registry.horse")
    events = db.one("SELECT COUNT(*) FROM integration.accounting_event_outbox")
    tickets = db.one("SELECT COUNT(*) FROM wagering.wager_ticket")
    if (horses > 4 or events > 0 or tickets > 0) and not force:
        sys.exit("The database is not freshly installed (%d horses, %d accounting events, %d tickets).\n"
                 "Reinstall it first:  database/install-db.sh --reset   (or pass --force to add history anyway)" % (horses, events, tickets))


def save_state(seed, today):
    with open(STATE, "w") as f:
        json.dump({"seed": seed, "today": today.isoformat()}, f)


def load_state():
    if not os.path.exists(STATE):
        sys.exit("Run phase1 first (no %s)." % STATE)
    with open(STATE) as f:
        s = json.load(f)
    return s["seed"], date.fromisoformat(s["today"])


AR_KEYS_SQL = ("SELECT CONCAT(d.value_key) FROM reference_data.ref_value d JOIN reference_data.ref_domain m ON m.id = d.domain_id "
               "WHERE m.domain_code = 'AR_IMPORT_EVENT' AND d.active")


def backlog(db):
    db.commit()
    rows = dict(db.q("SELECT status, COUNT(*) FROM integration.accounting_event_outbox GROUP BY status"))
    keys = [k for (k,) in db.q(AR_KEYS_SQL)]
    marks = ", ".join(["%s"] * len(keys))
    ar = db.one("SELECT COUNT(*) FROM integration.accounting_event_outbox o WHERE o.status = 'POSTED' "
                "AND CONCAT(o.source_module, ':', o.event_code) IN (%s) "
                "AND NOT EXISTS (SELECT 1 FROM financial_ar.ar_import a WHERE a.outbox_event_id = o.id)" % marks, keys) if keys else 0
    return rows, ar


def wait_drained(db, timeout, log):
    """Until every event is POSTED (or FAILED) and the AR import has taken every receivable event."""
    started = time.time()
    last = None
    stalled = 0
    while True:
        rows, ar = backlog(db)
        pending = rows.get("PENDING", 0) + rows.get("SENT", 0)
        state = (pending, ar, rows.get("POSTED", 0))
        if state != last:
            log("  outbox: %6d posted  %6d pending  %4d failed   |  AR import backlog %6d   (%ds)"
                % (rows.get("POSTED", 0), pending, rows.get("FAILED", 0), ar, time.time() - started))
            last = state
            stalled = 0
        else:
            stalled += 1
        if pending == 0 and ar == 0:
            failed = rows.get("FAILED", 0)
            if failed:
                log("  %d event(s) FAILED - see General Ledger > Event Monitor, or:" % failed)
                for code, err, n in db.q("SELECT event_code, LEFT(last_error, 160), COUNT(*) FROM integration.accounting_event_outbox "
                                         "WHERE status = 'FAILED' GROUP BY 1, 2 LIMIT 10"):
                    log("    %s x%d: %s" % (code, n, err))
            log("  drained.")
            return True
        if stalled == 24 and pending > 0:
            log("  no progress for 2 minutes - are the services running (scripts/run-all.sh)? still waiting ...")
        if time.time() - started > timeout:
            sys.exit("Timed out after %ds with %d events pending and %d AR imports outstanding." % (timeout, pending, ar))
        time.sleep(5)


def report(db, log):
    db.commit()
    q = [
        ("Horses", "SELECT COUNT(*) FROM horse_registry.horse"),
        ("Race meetings", "SELECT COUNT(*) FROM racing_operations.race_meeting"),
        ("Races (official)", "SELECT COUNT(*) FROM racing_operations.race WHERE status = 'OFFICIAL'"),
        ("Race entries", "SELECT COUNT(*) FROM racing_operations.race_entry"),
        ("Tote tickets", "SELECT COUNT(*) FROM wagering.wager_ticket"),
        ("Tote handle", "SELECT FORMAT(SUM(stake_amount), 2) FROM wagering.wager_ticket"),
        ("Prize awards", "SELECT COUNT(*) FROM prizes_settlement.prize_award"),
        ("Ticket payouts", "SELECT COUNT(*) FROM prizes_settlement.ticket_payout"),
        ("Members", "SELECT COUNT(*) FROM membership.club_member"),
        ("POS orders", "SELECT COUNT(*) FROM hospitality.pos_order"),
        ("Club events", "SELECT COUNT(*) FROM hospitality.club_event"),
        ("Stock movements", "SELECT COUNT(*) FROM inventory.stock_movement"),
        ("Purchase orders", "SELECT COUNT(*) FROM procurement.purchase_order"),
        ("Supplier invoices", "SELECT COUNT(*) FROM financial_ap.ap_invoice"),
        ("Customer invoices", "SELECT COUNT(*) FROM financial_ar.ar_invoice"),
        ("Customer receipts", "SELECT COUNT(*) FROM financial_ar.ar_receipt"),
        ("GL journals (posted)", "SELECT COUNT(*) FROM financial_gl.journal WHERE status = 'POSTED'"),
        ("Bank statement lines", "SELECT COUNT(*) FROM treasury.bank_transaction"),
        ("Bank reconciliations", "SELECT COUNT(*) FROM treasury.bank_reconciliation"),
        ("Audit events", "SELECT COUNT(*) FROM audit_compliance.audit_event"),
    ]
    for label, sql in q:
        log("  %-26s %s" % (label, db.one(sql)))
    rows, ar = backlog(db)
    log("  %-26s %s   AR import backlog %s" % ("Outbox by status", rows, ar))
    tb = db.q("SELECT a.account_code, a.name, SUM(l.debit) - SUM(l.credit) FROM financial_gl.journal_line l "
              "JOIN financial_gl.journal j ON j.id = l.journal_id AND j.status IN ('POSTED', 'REVERSED') "
              "JOIN financial_gl.gl_account a ON a.id = l.account_id GROUP BY a.account_code, a.name ORDER BY a.account_code")
    if tb:
        log("\n  Trial balance (debit +)")
        total = 0
        for code, name, bal in tb:
            total += bal
            log("    %-6s %-40s %16s" % (code, name[:40], "{:,.2f}".format(bal)))
        log("    %-47s %16s" % ("total (must be 0.00)", "{:,.2f}".format(total)))
