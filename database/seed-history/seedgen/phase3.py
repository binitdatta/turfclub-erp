"""Phase 3 - month-end: a bank reconciliation per month (each statement line matched to its posted GL line on the bank
account, opening + matched = closing, COMPLETED), then the finished months are soft-closed in the GL."""
from datetime import date, timedelta
from decimal import Decimal

from .clock import at, month_end
from .world import ACCOUNTANT

PREFIX_MODULE = [("ARR-", "AR"), ("APP-", "AP"), ("PRZ-A", "PRIZE"), ("REN-", "MEMBERSHIP"), ("CASH-DEP-", "GL"), ("PAYROLL-", "GL"),
                 ("MEDIA-", "GL"), ("SPONSOR-", "GL"), ("OPENING-", "GL")]


def run(db, today, seed, log):
    end = today - timedelta(days=1)
    start = today - timedelta(days=364)
    bank = 1
    gl_id = db.one("SELECT gl_account_id FROM treasury.bank_account WHERE id = %s", (bank,))
    last = db.one("SELECT MAX(statement_date) FROM treasury.bank_reconciliation WHERE bank_account_id = %s AND status = 'COMPLETED'", (bank,))
    closing = Decimal(db.one("SELECT closing_balance FROM treasury.bank_reconciliation WHERE bank_account_id = %s AND statement_date = %s",
                             (bank, last)) or 0) if last else Decimal("0.00")
    used = {i for (i,) in db.q("SELECT journal_line_id FROM treasury.bank_reconciliation_line WHERE journal_line_id IS NOT NULL")}
    d = start.replace(day=1)
    done = 0
    problems = 0
    while month_end(d) < today.replace(day=1):
        stmt = month_end(d)
        d = stmt + timedelta(days=1)
        if last and stmt <= last:
            continue
        rows = db.q("SELECT id, bank_reference, value_date, amount FROM treasury.bank_transaction WHERE bank_account_id = %s "
                    "AND status = 'IMPORTED' AND value_date <= %s ORDER BY value_date, id", (bank, stmt))
        if not rows:
            continue
        when = at(min(stmt + timedelta(days=4), end), 10, 0)
        db.at(when, ACCOUNTANT)
        total = sum(Decimal(r[3]) for r in rows)
        rid = db.ins("treasury.bank_reconciliation", dict(bank_account_id=bank, statement_date=stmt, opening_balance=closing,
                                                          closing_balance=closing + total, status="OPEN"))
        matched = Decimal(0)
        for tid, ref, vdate, amount in rows:
            jl = gl_line(db, gl_id, tid, ref, Decimal(amount), used)
            if jl is None:
                problems += 1
                log("  no posted GL line for statement line %s %s %s - left unmatched" % (ref, vdate, amount))
                continue
            used.add(jl)
            db.ins("treasury.bank_reconciliation_line", dict(reconciliation_id=rid, bank_transaction_id=tid, journal_line_id=jl,
                                                             matched_amount=amount))
            db.upd("treasury.bank_transaction", tid, dict(status="MATCHED"))
            matched += Decimal(amount)
        if matched == total:
            db.at(when + timedelta(minutes=45), ACCOUNTANT)
            for tid, _, _, _ in rows:
                db.upd("treasury.bank_transaction", tid, dict(status="RECONCILED"))
            db.upd("treasury.bank_reconciliation", rid, dict(status="COMPLETED"))
            closing += total
            done += 1
        else:
            db.commit()
            log("  %s reconciliation left OPEN (%d problem lines)" % (stmt, problems))
            break
        db.commit()
    log("  bank reconciliations completed: %d" % done)
    # month-end close: every month before last month is soft-closed (no more postings without reopening it)
    cutoff = (today.replace(day=1) - timedelta(days=1)).replace(day=1)
    db.at(at(min(today - timedelta(days=1), cutoff + timedelta(days=9)), 17, 0), ACCOUNTANT)
    n = 0
    for pid, code in db.q("SELECT id, period_code FROM financial_gl.fiscal_period WHERE entity_id = 1 AND end_date < %s AND status = 'OPEN' "
                          "AND end_date >= %s", (cutoff, start.replace(day=1))):
        db.upd("financial_gl.fiscal_period", pid, dict(status="SOFT_CLOSED"))
        n += 1
    db.real_time()
    db.commit()
    log("  fiscal periods soft-closed: %d (up to %s)" % (n, cutoff - timedelta(days=1)))


def gl_line(db, gl_id, tid, ref, amount, used):
    if ref.startswith(("FEE-", "INT-")):
        module, source = "TREASURY", "BNK-%d" % tid
    else:
        module = next((m for p, m in PREFIX_MODULE if ref.startswith(p)), None)
        source = ref
        if module is None:
            return None
    for lid, debit, credit in db.q(
            "SELECT l.id, l.debit, l.credit FROM financial_gl.journal_line l JOIN financial_gl.journal j ON j.id = l.journal_id "
            "WHERE j.entity_id = 1 AND j.source_module = %s AND j.source_reference = %s AND j.status IN ('POSTED', 'REVERSED') "
            "AND l.account_id = %s", (module, source, gl_id)):
        if lid not in used and Decimal(debit) - Decimal(credit) == amount:
            return lid
    return None
