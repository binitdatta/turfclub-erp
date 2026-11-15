"""Finance office: weekly cash banking, payroll, media-rights income, sponsorship (manual GL journals) and the monthly
stabling invoices of the training centre (AR invoices raised and posted in AR)."""
from datetime import date, timedelta
from decimal import Decimal

from .clock import at, month_end
from .money import half_up
from .p1_setup import manual_journal
from .world import ACCOUNTANT

STABLED_TRAINERS = 5      # the first trainers' strings are stabled at the Joliet training centre


class Finance:
    def __init__(self, w):
        self.w = w
        self.db = w.db
        self.ar_native = []      # AR invoices raised in AR (stabling): dict(id, number, party, date, due, gross)
        self.bank_journals = []  # (date, reference, signed amount, text) - manual journals on 1100

    def daily(self, d):
        w = self.w
        if d == w.win.start:
            return
        if d.weekday() == 0:
            self.bank_cash(d)
        if d.day == 1:
            self.stabling(d)
        if d.day == 10 or (d.day in (11, 12) and _weekend_shift(d, 10)):
            if d.weekday() < 5 and not self._done(("MEDIA", d.year, d.month)):
                self.media(d)
        last_wd = _last_weekday(d)
        if d == last_wd:
            self.payroll(d)
        if d.month in (3, 6, 9, 12) and d.day == 20 and d.weekday() < 5 or (d.month in (3, 6, 9, 12) and d.day in (21, 22) and d.weekday() == 0):
            if not self._done(("SPONSOR", d.year, d.month)):
                self.sponsorship(d)

    def _done(self, key):
        s = getattr(self, "_keys", set())
        self._keys = s
        if key in s:
            return True
        s.add(key)
        return False

    def bank_cash(self, d):
        w = self.w
        amount = half_up(w.cash_week)
        if amount <= 0:
            return
        w.db.at(at(d, 11, 0), ACCOUNTANT)
        ref = "CASH-DEP-%s" % d.isoformat()
        manual_journal(w, d, ref, [("1100", amount, None, "Cash banked - tote and outlets, week to %s" % (d - timedelta(days=1))),
                                   ("1110", None, amount, "Cash banked - tote and outlets")])
        self.bank_journals.append((d, ref, amount, "Cash and card takings banked"))
        w.cash_week -= amount

    def payroll(self, d):
        w = self.w
        total = sum(s for _, s in w.employees)
        total = half_up(total * Decimal(str(round(w.rnd.uniform(0.98, 1.06), 3))))  # overtime / casual raceday staff
        if d.month == 12:
            total += Decimal("18500.00")                                              # holiday bonus
        w.db.at(at(d, 15, 30), ACCOUNTANT)
        ref = "PAYROLL-%04d-%02d" % (d.year, d.month)
        manual_journal(w, d, ref, [("5700", total, None, "Salaries and wages %s" % d.strftime("%B %Y")),
                                   ("1100", None, total, "Net pay and payroll taxes %s" % d.strftime("%B %Y"))])
        self.bank_journals.append((d, ref, -total, "Payroll %s" % d.strftime("%B %Y")))

    def media(self, d):
        w = self.w
        amount = Decimal(w.between(930, 1090) * 1000)
        if d.month in (6, 7, 8):
            amount += Decimal(120000)
        w.db.at(at(d, 9, 45), ACCOUNTANT)
        ref = "MEDIA-%04d-%02d" % (d.year, d.month)
        manual_journal(w, d, ref, [("1100", amount, None, "Media rights and simulcast fees %s" % d.strftime("%B %Y")),
                                   ("4900", None, amount, "Racing Media Partners - simulcast and data rights")])
        self.bank_journals.append((d, ref, amount, "Racing Media Partners - rights fee"))

    def sponsorship(self, d):
        w = self.w
        amount = Decimal("125000.00")
        w.db.at(at(d, 10, 15), ACCOUNTANT)
        ref = "SPONSOR-%04d-Q%d" % (d.year, (d.month - 1) // 3 + 1)
        manual_journal(w, d, ref, [("1100", amount, None, "Race sponsorship - quarter"),
                                   ("4900", None, amount, "Lakeside Commercial Bank - race series sponsorship")])
        self.bank_journals.append((d, ref, amount, "Lakeside Commercial Bank - sponsorship"))

    def stabling(self, d):
        """Owners of horses stabled at the training centre are invoiced for the month just ended (AR invoice, revenue 4800)."""
        w, db = self.w, self.db
        stabled = [h for h in w.horses.values() if h.status == "ACTIVE" and h.trainer in w.trainers[:STABLED_TRAINERS]
                   and h.active_from < d - timedelta(days=10)]
        by_owner = {}
        for h in stabled:
            by_owner.setdefault(w.main_owner(h), []).append(h)
        prev = d - timedelta(days=1)
        t = at(d, 9, 0)
        for owner, hs in sorted(by_owner.items()):
            t += timedelta(minutes=w.between(1, 4))
            db.at(t, ACCOUNTANT)
            number = db.next_doc("ARI", d)
            terms = int(w.fee("AR", "TERMS_DAYS", Decimal(30)))
            iid = db.ins("financial_ar.ar_invoice", dict(entity_id=1, customer_party_id=owner, invoice_number=number, invoice_date=d,
                                                         due_date=d + timedelta(days=terms), currency="USD", gross_amount=Decimal("0.00"),
                                                         source_module="AR", receivable_account_id=w.accounts["1210"],
                                                         accounted_by_source=False, status="DRAFT"))
            lines = [("Stabling - %d horse%s, %s" % (len(hs), "" if len(hs) == 1 else "s", prev.strftime("%B %Y")),
                      Decimal(300 * len(hs)).quantize(Decimal("0.01")))]
            if w.chance(0.35):
                lines.append(("Farrier call-out", Decimal("150.00")))
            if w.chance(0.15):
                lines.append(("Box rest supervision", Decimal("220.00")))
            for n, (text, amount) in enumerate(lines, 1):
                db.ins("financial_ar.ar_invoice_line", dict(invoice_id=iid, line_no=n, revenue_account_id=w.accounts["4800"],
                                                            description=text, amount=amount, tax_amount=Decimal("0.00")))
            gross = sum(a for _, a in lines)
            db.upd("financial_ar.ar_invoice", iid, dict(gross_amount=gross))
            db.upd("financial_ar.ar_invoice", iid, dict(status="POSTED"))
            db.publish("AR", "AR_INVOICE_POSTED", number + "-R4800", d, gross, owner, "Invoice %s %s" % (number, w.parties[owner].name),
                       debit="1210", credit="4800")
            self.ar_native.append(dict(id=iid, number=number, party=owner, date=d, due=d + timedelta(days=terms), gross=gross))
            w.count("stabling invoices")


def _last_weekday(d):
    e = month_end(d)
    while e.weekday() >= 5:
        e -= timedelta(days=1)
    return e


def _weekend_shift(d, day):
    target = d.replace(day=day)
    return target.weekday() >= 5
