"""Phase 2 - after the relays have posted phase 1 and AR has imported the receivables:
customer receipts (members settle their monthly accounts, owners pay fees, a few cheques bounce, Blue Ridge Bloodstock
stops paying), then the bank statement lines of the year and the bank's own charges and interest (posted to the GL by
treasury, as the Bank Statement screen's "Post to GL" does)."""
import random
from datetime import date, datetime, timedelta
from decimal import Decimal

from .clock import at, month_end
from .money import half_up
from .world import ACCOUNTANT

BLUE_RIDGE = 7


def business_day(d, n):
    while n > 0:
        d += timedelta(days=1)
        if d.weekday() < 5:
            n -= 1
    return d


def run(db, today, seed, log):
    rnd = random.Random(seed + 2)
    end = today - timedelta(days=1)
    start = today - timedelta(days=364)
    bank = 1
    bank_gl = db.one("SELECT a.account_code FROM treasury.bank_account b JOIN financial_gl.gl_account a ON a.id = b.gl_account_id WHERE b.id = %s", (bank,))
    accounts = {i: c for i, c in db.q("SELECT id, account_code FROM financial_gl.gl_account")}
    stop_blue_ridge = today - timedelta(days=125)

    # ------------------------------------------------------------------ customer receipts
    invoices = db.q("SELECT i.id, i.invoice_number, i.customer_party_id, i.invoice_date, i.due_date, i.gross_amount, i.source_module, "
                    "i.source_reference, i.receivable_account_id, p.display_name, "
                    "i.gross_amount - COALESCE((SELECT SUM(r.amount) FROM financial_ar.ar_receipt r WHERE r.invoice_id = i.id AND r.status <> 'REVERSED'), 0), "
                    "COALESCE((SELECT DATE(MIN(o.created_at)) FROM financial_ar.ar_import a JOIN integration.accounting_event_outbox o "
                    "ON o.id = a.outbox_event_id WHERE a.invoice_id = i.id), i.invoice_date) "
                    "FROM financial_ar.ar_invoice i JOIN enterprise_core.party p ON p.id = i.customer_party_id "
                    "WHERE i.status IN ('POSTED', 'PART_PAID') AND i.invoice_date <= %s "
                    "ORDER BY i.invoice_date, i.source_module, COALESCE(i.source_reference, i.invoice_number)", (end,))
    slow = {pid for pid in sorted({r[2] for r in invoices}) if rnd.random() < 0.1}
    plan = []   # (day, invoice row, amount)
    for row in invoices:
        iid, number, party, inv_date, due, gross, module, ref, recv, name, open_, raised = row
        row = row[:11]
        open_ = Decimal(open_)
        if open_ <= 0 or module == "MEMBERSHIP":
            continue                                     # membership fees are marked paid in Membership (settled via the import)
        if party == BLUE_RIDGE and inv_date >= stop_blue_ridge:
            continue                                     # story: Blue Ridge Bloodstock's unpaid fees
        if module == "HOSPITALITY" and ref and ref.startswith("POS"):
            # member accounts: the month's bills are settled around the 10th of the next month
            pay = month_end(inv_date) + timedelta(days=rnd.randint(7, 14))
        elif module == "HOSPITALITY":
            # event bookings: paid between confirmation and the event, or soon after
            pay = raised + timedelta(days=rnd.randint(1, 12)) if rnd.random() < 0.75 else inv_date + timedelta(days=rnd.randint(1, 14))
        elif party in slow:
            pay = inv_date + timedelta(days=rnd.randint(45, 110))
        else:
            pay = inv_date + timedelta(days=rnd.randint(4, 40))
        pay = max(pay, raised, inv_date if module != "HOSPITALITY" else raised)
        if pay > end:
            continue                                     # still open today
        if rnd.random() < 0.03 and open_ >= 200:
            half = half_up(open_ / 2)
            plan.append((pay, row, half))
            later = pay + timedelta(days=rnd.randint(10, 30))
            if later <= end:
                plan.append((later, row, open_ - half))
        else:
            plan.append((pay, row, open_))
    plan.sort(key=lambda x: (x[0], x[1][0]))
    bounced = set()
    candidates = [k for k, (d, row, amt) in enumerate(plan) if amt >= 300 and row[6] in ("RACING", "HORSE", "AR") and d < end - timedelta(days=30)]
    for k in rnd.sample(candidates, min(5, len(candidates))):
        bounced.add(k)
    receipts = []
    represent = []
    n = 0
    for k, (d, row, amount) in enumerate(plan):
        iid, number, party, inv_date, due, gross, module, ref, recv, name, open_ = row
        db.at(at(d, 9, 30) + timedelta(minutes=rnd.randint(0, 420)), ACCOUNTANT)
        rref = receipt(db, iid, number, party, name, d, amount, recv, accounts, bank_gl)
        receipts.append((d, rref, amount, "cheque" if k in bounced else "transfer"))
        n += 1
        if k in bounced:
            back = business_day(d, rnd.randint(3, 5))
            db.at(at(back, 11, 0), ACCOUNTANT)
            reverse(db, iid, number, party, rref, back, amount, recv, accounts, bank_gl)
            receipts.append((back, rref + "-R", -amount, "returned"))
            again = back + timedelta(days=rnd.randint(8, 20))
            if len(represent) < 4 and again <= end:
                represent.append((again, row, amount))
        if n % 1000 == 0:
            db.commit()
            log("  %d receipts" % n)
    for d, row, amount in sorted(represent, key=lambda x: x[0]):
        iid, number, party, inv_date, due, gross, module, ref, recv, name, open_ = row
        db.at(at(d, 10, 0), ACCOUNTANT)
        rref = receipt(db, iid, number, party, name, d, amount, recv, accounts, bank_gl)
        receipts.append((d, rref, amount, "transfer"))
    db.commit()
    log("  customer receipts: %d (%d cheques returned)" % (len([r for r in receipts if r[2] > 0]), len(bounced)))

    # ------------------------------------------------------------------ bank statement lines
    lines = []
    for jdate, module, ref, debit, credit, text in db.q(
            "SELECT j.journal_date, j.source_module, j.source_reference, l.debit, l.credit, l.description FROM financial_gl.journal_line l "
            "JOIN financial_gl.journal j ON j.id = l.journal_id AND j.status = 'POSTED' "
            "JOIN financial_gl.gl_account a ON a.id = l.account_id AND a.account_code = %s WHERE j.journal_date <= %s ORDER BY j.id",
            (bank_gl, end)):
        amount = Decimal(debit) - Decimal(credit)
        if module == "GL":
            lag = 0 if ref.startswith(("PAYROLL", "OPENING")) else 1
            desc = {"CASH": "Cash and card deposit", "PAYR": "Payroll - ACH batch", "MEDI": "Racing Media Partners LLC - wire",
                    "SPON": "Lakeside Commercial Bank - sponsorship", "OPEN": "Balance brought forward"}.get(ref[:4], text)
        elif module == "PRIZE":
            lag, desc = 1, "ACH credit transfer " + ref
        elif module == "AP":
            lag, desc = rnd.randint(0, 2), "Supplier payment " + ref
        elif module == "MEMBERSHIP":
            lag, desc = rnd.randint(1, 2), "Cheque deposit " + ref
        else:
            lag, desc = 1, text
        lines.append((business_day(jdate, lag) if lag else jdate, ref, amount, desc[:250]))
    for d, rref, amount, kind in receipts:
        if amount > 0:
            lines.append((business_day(d, 1 if kind == "cheque" else rnd.randint(0, 1)) if kind != "transfer" or rnd.random() < 0.5 else d,
                          rref, amount, ("Cheque deposit " if kind == "cheque" else "Incoming transfer ") + rref))
        else:
            lines.append((d, rref, amount, "Returned cheque - refer to drawer " + rref[:-2]))
    lines = [l for l in lines if l[0] <= end]
    lines.sort(key=lambda l: (l[0], l[1]))
    existing = {r for (r,) in db.q("SELECT bank_reference FROM treasury.bank_transaction WHERE bank_account_id = %s", (bank,))}
    by_month = {}
    for l in lines:
        by_month.setdefault((l[0].year, l[0].month), []).append(l)
    count = 0
    for (y, m), month_lines in sorted(by_month.items()):
        imported = min(business_day(month_end(date(y, m, 1)), 2), end)
        db.at(at(imported, 8, 15), ACCOUNTANT)
        for value_date, ref, amount, desc in month_lines:
            if ref in existing or amount == 0:
                continue
            db.ins("treasury.bank_transaction", dict(bank_account_id=bank, bank_reference=ref, value_date=value_date, amount=amount,
                                                     description=desc, status="IMPORTED"))
            existing.add(ref)
            count += 1
        # the bank's own items on the month-end statement: fees (debit) and interest (credit), sent to the GL by treasury
        me = month_end(date(y, m, 1))
        while me.weekday() >= 5:
            me -= timedelta(days=1)
        if me <= end:
            fee = Decimal(rnd.randint(2500, 4800)) / 100
            interest = Decimal(rnd.randint(28000, 115000)) / 100
            for ref, amount, desc in (("FEE-%04d-%02d" % (y, m), -fee, "Account maintenance and transaction fees"),
                                      ("INT-%04d-%02d" % (y, m), interest, "Credit interest")):
                if ref in existing:
                    continue
                tid = db.ins("treasury.bank_transaction", dict(bank_account_id=bank, bank_reference=ref, value_date=me, amount=amount,
                                                               description=desc, status="IMPORTED"))
                existing.add(ref)
                count += 1
                charge = amount < 0
                db.publish("TREASURY", "BANK_CHARGE" if charge else "BANK_INTEREST", "BNK-%d" % tid, me, abs(amount), None,
                           "%s Lakeside Commercial Bank - operating %s %s" % ("Bank charge" if charge else "Bank interest", ref, desc),
                           debit=None if charge else bank_gl, credit=bank_gl if charge else None)
        db.commit()
    log("  bank statement lines: %d" % count)
    db.real_time()
    db.commit()


def receipt(db, iid, number, party, name, d, amount, recv, accounts, bank_gl):
    """ReceiptService.record (+ clear): PENDING -> CLEARED, AR_RECEIPT Dr bank / Cr the invoice's receivable."""
    ref = db.next_doc("ARR", d)
    rid = db.ins("financial_ar.ar_receipt", dict(invoice_id=iid, receipt_reference=ref, received_on=d, amount=amount, status="PENDING",
                                                 bank_account_id=1, accounted_by_source=False))
    db.upd("financial_ar.ar_receipt", rid, dict(status="CLEARED"))
    db.publish("AR", "AR_RECEIPT", ref, d, amount, party, ("Receipt %s for %s %s" % (ref, number, name))[:255],
               debit=bank_gl, credit=accounts.get(recv))
    refresh(db, iid)
    return ref


def reverse(db, iid, number, party, rref, d, amount, recv, accounts, bank_gl):
    rid = db.one("SELECT id FROM financial_ar.ar_receipt WHERE receipt_reference = %s", (rref,))
    db.upd("financial_ar.ar_receipt", rid, dict(status="REVERSED"))
    db.publish("AR", "AR_RECEIPT_REVERSAL", rref + "-R", d, amount, party, "Receipt reversed %s %s" % (rref, number),
               debit=accounts.get(recv), credit=bank_gl)
    refresh(db, iid)


def refresh(db, iid):
    gross, status = db.one("SELECT gross_amount, status FROM financial_ar.ar_invoice WHERE id = %s", (iid,))
    cleared = Decimal(db.one("SELECT COALESCE(SUM(amount), 0) FROM financial_ar.ar_receipt WHERE invoice_id = %s AND status = 'CLEARED'", (iid,)))
    target = "POSTED" if cleared == 0 else ("PAID" if cleared >= Decimal(gross) else "PART_PAID")
    if target != status:
        db.upd("financial_ar.ar_invoice", iid, dict(status=target))
