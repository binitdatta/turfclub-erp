"""Inventory, purchasing and payables: weekly issues, reorders (requisition -> PO -> goods receipt), supplier invoices with
three-way match, utility / insurance / vet bills, weekly payment runs; stocktake adjustments."""
from datetime import date, datetime, timedelta
from decimal import Decimal

from .clock import at, month_end
from .money import half_up
from .world import ACCOUNTANT, BUYER, STOREKEEPER, TCADMIN

GL_CLASS = {"FEED": "FEED", "BEDDING": "FEED", "FNB_BEV": "FNB", "FNB_FOOD": "FNB", "STORES": "STORES"}
SUFFIX = {"FEED": "", "FNB": "_FNB", "STORES": "_STORES"}
INV_PREFIX = {"PRAIRIE": "PF", "LAKESHORE": "LB", "MIDWEST": "MRS", "HEARTLAND": "HHG", "GLVET": "GLV", "WINDYFOOD": "WCF",
              "TRACKPRO": "TP", "COMMONWLTH": "CUS", "MIDINSURE": "MMI", "SECURA": "SEC", "EQUIVET": "EVI"}
STORY_LOW = ["FEED-OATS-25", "BEV-BOURBON", "STO-BANDAGE"]   # end the year below their reorder point


class Supply:
    def __init__(self, w):
        self.w = w
        self.db = w.db
        self.onhand = {}       # sku -> qty at its home location (the generator's own history)
        self.on_order = {}     # sku -> qty
        self.pos = []          # open purchase orders
        self.to_invoice = []   # (day, po)
        self.invoices = []     # posted AP invoices: dict(id, supplier, due, gross, paid)
        self.inv_seq = {}
        self.seed_stock = {}

    def go_live(self, opening_qty):
        w, db = self.w, self.db
        for it in w.items.values():
            self.onhand[it["sku"]] = opening_qty.get(it["sku"], Decimal(0))
            self.on_order[it["sku"]] = Decimal(0)
        # stock the install seed added a week before go-live+1y (OPENING adjustments dated today - 7)
        for sku, loc, qty, moved in db.q(
                "SELECT i.sku, l.code, m.quantity, m.moved_at FROM inventory.stock_movement m JOIN inventory.inventory_item i ON i.id = m.item_id "
                "JOIN inventory.stock_location l ON l.id = m.to_location_id WHERE m.reference_type = 'OPENING' AND m.created_by = 'seed-script'"):
            self.seed_stock.setdefault(moved.date(), []).append((sku, loc, Decimal(qty)))

    # ------------------------------------------------------------------ daily
    def daily(self, d):
        w = self.w
        for sku, loc, qty in self.seed_stock.get(d, []):
            if w.items[sku]["loc"] == loc:
                self.onhand[sku] += qty
        wd = d.weekday()
        if wd == 0:
            self.issues(d, ["FEED", "BEDDING", "STORES", "FNB_BEV", "FNB_FOOD"])
        if wd == 4:
            self.issues(d, ["FNB_BEV", "FNB_FOOD"])
        if wd == 1:
            self.reorder(d)
        self.receipts(d)
        self.supplier_invoices(d)
        if d.day == 3:
            self.monthly_bills(d)
        if wd == 3:
            self.payment_run(d)
        if wd == 4 and (d + timedelta(days=7)).month != d.month:
            self.stocktake(d)
        if d >= w.win.end - timedelta(days=2):
            self.story_low_stock(d)

    # ------------------------------------------------------------------ inventory
    def movement(self, d, when, it, kind, qty, from_loc=None, to_loc=None, ref_type="MANUAL", ref_id=None, unit_cost=None, publish=True):
        w, db = self.w, self.db
        cost = unit_cost if unit_cost is not None else it["cost"]
        mid = db.ins("inventory.stock_movement", dict(item_id=it["id"], from_location_id=w.locations[from_loc] if from_loc else None,
                                                      to_location_id=w.locations[to_loc] if to_loc else None, movement_type=kind,
                                                      quantity=qty, reference_type=ref_type, reference_id=ref_id,
                                                      moved_at=when.replace(microsecond=0), unit_cost=cost))
        w.count("stock movements")
        if publish:
            base = {"ISSUE": "STOCK_ISSUE", "RETURN": "STOCK_RETURN", "ADJUSTMENT": "STOCK_GAIN" if to_loc else "STOCK_ADJUSTMENT"}.get(kind)
            value = half_up(qty * cost)
            if base and value > 0:
                where = from_loc or to_loc
                code = base + SUFFIX[GL_CLASS[it["cat"]]]
                db.publish("INVENTORY", code, "MOV-%d" % mid, when.date(), value, None,
                           "%s %s %s %s at %s (MOV-%d)" % (kind, _plain(qty), it["uom"], it["sku"], where, mid))
        return mid

    def issues(self, d, cats):
        w, db = self.w, self.db
        t = at(d, 7, 15)
        for it in sorted(w.items.values(), key=lambda x: x["sku"]):
            if it["cat"] not in cats:
                continue
            share = Decimal("0.5") if it["cat"].startswith("FNB") else Decimal("1")
            qty = (it["weekly"] * share * Decimal(str(round(w.rnd.uniform(0.7, 1.3), 2)))).quantize(Decimal(1))
            if it["uom"] == "KG":
                qty = (it["weekly"] * share * Decimal(str(round(w.rnd.uniform(0.7, 1.3), 3)))).quantize(Decimal("0.001"))
            qty = min(qty, self.onhand[it["sku"]])
            if qty <= 0:
                continue
            t += timedelta(minutes=w.between(1, 4))
            db.at(t, STOREKEEPER)
            self.movement(d, t, it, "ISSUE", qty, from_loc=it["loc"])
            self.onhand[it["sku"]] -= qty
            w.count("stock issues")

    def stocktake(self, d):
        w, db = self.w, self.db
        t = at(d, 16, 0)
        for it in w.rnd.sample(list(w.items.values()), 6):
            if self.onhand[it["sku"]] < 4:
                continue
            t += timedelta(minutes=w.between(3, 9))
            db.at(t, STOREKEEPER)
            qty = Decimal(w.between(1, 3))
            if w.chance(0.7):
                self.movement(d, t, it, "ADJUSTMENT", qty, from_loc=it["loc"])
                self.onhand[it["sku"]] -= qty
            else:
                self.movement(d, t, it, "ADJUSTMENT", qty, to_loc=it["loc"])
                self.onhand[it["sku"]] += qty
            w.count("stocktake adjustments")

    def story_low_stock(self, d):
        w, db = self.w, self.db
        if getattr(self, "low_done", False):
            return
        self.low_done = True
        t = at(d, 15, 30)
        for sku in STORY_LOW:
            it = w.items[sku]
            total = Decimal(db.one("SELECT COALESCE(SUM(CASE WHEN m.to_location_id IS NOT NULL THEN m.quantity ELSE -m.quantity END), 0) "
                                   "FROM inventory.stock_movement m WHERE m.item_id = %s AND m.movement_type <> 'TRANSFER'", (it["id"],)))
            target = (it["reorder"] * Decimal("0.6")).quantize(Decimal(1))
            take = min(total - target, self.onhand[sku])
            if take > 0:
                t += timedelta(minutes=5)
                db.at(t, STOREKEEPER)
                self.movement(d, t, it, "ISSUE", take, from_loc=it["loc"])
                self.onhand[sku] -= take
        w.stats["story: below reorder point"] = ", ".join(STORY_LOW)

    # ------------------------------------------------------------------ purchasing
    def reorder(self, d):
        w, db = self.w, self.db
        need = []
        for it in sorted(w.items.values(), key=lambda x: x["sku"]):
            if d >= w.win.end - timedelta(days=10) and it["sku"] in STORY_LOW:
                continue
            if self.onhand[it["sku"]] + self.on_order[it["sku"]] <= it["reorder"] * Decimal("1.2"):
                qty = (it["reorder"] * 2 - self.onhand[it["sku"]] + it["weekly"]).quantize(Decimal(1))
                if qty > 0:
                    need.append((it, qty))
        if not need:
            return
        db.at(at(d, 8, 50), STOREKEEPER)
        req_no = db.next_doc("REQ", d)
        rid = db.ins("procurement.purchase_requisition", dict(entity_id=1, requester_party_id=3, requisition_no=req_no, requested_on=d,
                                                              status="DRAFT"))
        for n, (it, qty) in enumerate(need, 1):
            db.ins("procurement.purchase_requisition_line", dict(requisition_id=rid, line_no=n, item_id=it["id"], quantity=qty,
                                                                 estimated_unit_cost=it["cost"], needed_by=d + timedelta(days=7)))
        db.upd("procurement.purchase_requisition", rid, dict(status="SUBMITTED"))
        db.at(at(d, 13, 20), BUYER)
        db.upd("procurement.purchase_requisition", rid, dict(status="APPROVED"))
        # one purchase order per supplier
        by_sup = {}
        for it, qty in need:
            by_sup.setdefault(it["supplier"], []).append((it, qty))
        t = at(d, 14, 0)
        for sup, lines in sorted(by_sup.items()):
            sid, spid, terms, status = w.suppliers[sup]
            t += timedelta(minutes=w.between(4, 12))
            db.at(t, BUYER)
            po_no = db.next_doc("PO", d)
            pid = db.ins("procurement.purchase_order", dict(entity_id=1, supplier_id=sid, requisition_id=rid, po_number=po_no,
                                                            ordered_on=d, currency="USD", status="DRAFT"))
            po = dict(id=pid, no=po_no, supplier=sup, lines=[], day=d, receipts=[])
            for n, (it, qty) in enumerate(lines, 1):
                price = (it["cost"] * Decimal(str(round(w.rnd.uniform(0.97, 1.04), 3)))).quantize(Decimal("0.0001"))
                lid = db.ins("procurement.purchase_order_line", dict(po_id=pid, line_no=n, item_id=it["id"], ordered_qty=qty, unit_price=price,
                                                                     received_qty=0))
                po["lines"].append(dict(id=lid, it=it, qty=qty, price=price, received=Decimal(0), invoiced=Decimal(0)))
                self.on_order[it["sku"]] += qty
            db.upd("procurement.purchase_order", pid, dict(status="APPROVED"))
            db.upd("procurement.purchase_order", pid, dict(status="SENT"))
            po["status"] = "SENT"
            po["deliver"] = d + timedelta(days=w.between(2, 6))
            po["partial"] = w.chance(0.1)
            self.pos.append(po)
            w.count("purchase orders")
        db.at(t + timedelta(minutes=15), BUYER)
        db.upd("procurement.purchase_requisition", rid, dict(status="CLOSED"))
        w.count("requisitions")

    def receipts(self, d):
        w, db = self.w, self.db
        for po in [p for p in self.pos if p["status"] in ("SENT", "PART_RECEIVED") and p["deliver"] == d]:
            when = at(d, 7, 30) + timedelta(minutes=w.between(0, 200))
            db.at(when, BUYER)
            gr_no = db.next_doc("GRN", d)
            gid = db.ins("procurement.goods_receipt", dict(po_id=po["id"], receipt_number=gr_no, received_at=when, received_by_party_id=3,
                                                           status="DRAFT"))
            lines = []
            first_partial = po["partial"] and po["status"] == "SENT"
            for l in po["lines"]:
                out = l["qty"] - l["received"]
                if out <= 0:
                    continue
                received = out
                if first_partial and w.chance(0.6):
                    received = (out * Decimal("0.6")).quantize(Decimal(1)) if l["it"]["uom"] != "KG" else (out * Decimal("0.6")).quantize(Decimal("0.001"))
                    if received <= 0:
                        continue
                accepted = received
                if w.chance(0.04) and received >= 5:
                    accepted = received - Decimal(w.between(1, 2))   # damaged on arrival
                lid = db.ins("procurement.goods_receipt_line", dict(receipt_id=gid, po_line_id=l["id"], stock_location_id=w.locations[l["it"]["loc"]],
                                                                    received_qty=received, accepted_qty=accepted))
                lines.append((lid, l, accepted))
            if not lines:
                db.x("DELETE FROM procurement.goods_receipt WHERE id = %s", (gid,))
                continue
            post = when + timedelta(minutes=w.between(10, 40))
            db.at(post, BUYER)
            by_class = {}
            for lid, l, accepted in lines:
                if accepted > 0:
                    self.movement(d, post, l["it"], "RECEIPT", accepted, to_loc=l["it"]["loc"], ref_type="GOODS_RECEIPT_LINE", ref_id=lid,
                                  unit_cost=l["price"], publish=False)
                    self.onhand[l["it"]["sku"]] += accepted
                l["received"] += accepted
                self.on_order[l["it"]["sku"]] -= accepted
                if accepted > 0:
                    db.x("UPDATE procurement.purchase_order_line SET received_qty = received_qty + %s, updated_by = %s WHERE id = %s",
                         (accepted, db.actor, l["id"]))
                cls = GL_CLASS[l["it"]["cat"]]
                by_class[cls] = by_class.get(cls, Decimal(0)) + half_up(accepted * l["price"])
            db.upd("procurement.goods_receipt", gid, dict(status="POSTED"))
            all_in = all(l["received"] >= l["qty"] for l in po["lines"])
            any_in = any(l["received"] > 0 for l in po["lines"])
            target = "RECEIVED" if all_in else "PART_RECEIVED" if any_in else "SENT"
            if target != po["status"]:
                db.upd("procurement.purchase_order", po["id"], dict(status=target))
                po["status"] = target
            sid, spid, terms, _ = w.suppliers[po["supplier"]]
            for cls, value in by_class.items():
                if value > 0:
                    db.publish("PROCUREMENT", "GOODS_RECEIVED" + SUFFIX[cls], "%s-%s" % (gr_no, cls), d, value, spid,
                               "Goods received %s (%s, %s, %s)" % (gr_no, po["no"], po["supplier"], cls))
            w.count("goods receipts")
            if po["status"] == "PART_RECEIVED":
                # rejected goods are not re-sent: the order stays part-received unless the rest is still to come
                if any(l["received"] < l["qty"] for l in po["lines"]) and po["partial"]:
                    po["deliver"] = d + timedelta(days=w.between(4, 9))
                    po["partial"] = False
            self.to_invoice.append((d + timedelta(days=w.between(2, 12)), po))

    # ------------------------------------------------------------------ payables
    def next_invoice_no(self, sup):
        self.inv_seq[sup] = self.inv_seq.get(sup, self.w.between(10000, 60000)) + self.w.between(3, 40)
        return "%s-%d" % (INV_PREFIX.get(sup, sup[:3]), self.inv_seq[sup])

    def supplier_invoices(self, d):
        w, db = self.w, self.db
        for item in [x for x in self.to_invoice if x[0] == d]:
            self.to_invoice.remove(item)
            _, po = item
            if d >= w.win.today:
                continue
            lines = [(l, half_up(l["received"] * l["price"]) - l["invoiced"]) for l in po["lines"]]
            lines = [(l, v) for l, v in lines if v > 0]
            if not lines:
                continue
            sid, spid, terms, _ = w.suppliers[po["supplier"]]
            inv_date = d - timedelta(days=w.between(0, 3))
            db.at(at(d, 10, 0) + timedelta(minutes=w.between(0, 300)), ACCOUNTANT)
            number = self.next_invoice_no(po["supplier"])
            rows = []
            for l, v in lines:
                amount = v
                if w.chance(0.12):
                    amount = half_up(v * Decimal("1.012"))      # supplier billed a little above the PO price
                tax = half_up(amount * Decimal("0.0825")) if l["it"]["cat"] == "STORES" else Decimal("0.00")
                rows.append((l, amount, tax))
            gross = sum(a + t for _, a, t in rows)
            iid = db.ins("financial_ap.ap_invoice", dict(entity_id=1, supplier_id=sid, po_id=po["id"], invoice_number=number,
                                                         invoice_date=inv_date, due_date=inv_date + timedelta(days=terms), currency="USD",
                                                         gross_amount=gross, status="DRAFT"))
            grni_account = w.accounts["2110"]
            for n, (l, amount, tax) in enumerate(rows, 1):
                db.ins("financial_ap.ap_invoice_line", dict(invoice_id=iid, line_no=n, po_line_id=l["id"], expense_account_id=grni_account,
                                                            description=("%s L%d %s" % (po["no"], n, l["it"]["desc"]))[:255],
                                                            amount=amount, tax_amount=tax))
            self.approve_and_post(iid, number, inv_date, po["supplier"], spid, gross, rows, d, matched=True)
            for l, amount, tax in rows:
                l["invoiced"] += amount
            w.count("supplier invoices (PO)")

    def approve_and_post(self, iid, number, inv_date, sup, spid, gross, rows, d, matched):
        """Separate approver (tcadmin) then POST: AP_INVOICE_POSTED (GRNI cleared), AP_PRICE_VARIANCE, AP_INVOICE_EXPENSE, AP_INVOICE_TAX."""
        w, db = self.w, self.db
        db.at(at(d + timedelta(days=1), 9, 30) + timedelta(minutes=w.between(0, 60)), TCADMIN)
        db.upd("financial_ap.ap_invoice", iid, dict(status="APPROVED"))
        db.at(at(d + timedelta(days=1), 11, 0) + timedelta(minutes=w.between(0, 60)), ACCOUNTANT)
        db.upd("financial_ap.ap_invoice", iid, dict(status="POSTED"))
        ref = "AP-%d" % iid
        text = "%s %s" % (number, sup)
        if matched:
            grni = sum(min(a, half_up(l["received"] * l["price"]) - l["invoiced"]) for l, a, _ in rows)
            variance = sum(a for _, a, _ in rows) - grni
            db.publish("AP", "AP_INVOICE_POSTED", ref + "-GRNI", inv_date, grni, spid, "Supplier invoice %s - goods received" % text)
            db.publish("AP", "AP_PRICE_VARIANCE", ref + "-PPV", inv_date, variance, spid, "Supplier invoice %s - price variance" % text)
            if variance > 0:
                w.count("price variances")
        else:
            by_acc = {}
            for code, amount, _ in rows:
                by_acc[code] = by_acc.get(code, Decimal(0)) + amount
            for code, amount in by_acc.items():
                db.publish("AP", "AP_INVOICE_EXPENSE", ref + "-E" + code, inv_date, amount, spid, "Supplier invoice " + text, debit=code)
        tax = sum(t for _, _, t in rows)
        db.publish("AP", "AP_INVOICE_TAX", ref + "-TAX", inv_date, tax, spid, "Supplier invoice %s - purchase tax" % text)
        terms = w.suppliers[sup][2]
        self.invoices.append(dict(id=iid, supplier=sup, party=spid, number=number, date=inv_date, due=inv_date + timedelta(days=terms),
                                  gross=gross, paid=Decimal(0)))

    def monthly_bills(self, d):
        """Non-PO supplier invoices: utilities, insurance (quarterly), event security, veterinary services."""
        w, db = self.w, self.db
        bills = [("COMMONWLTH", "5710", "Electricity, water and track irrigation", w.between(17000, 26000)),
                 ("SECURA", "5730", "Raceday security and stewarding staff", w.between(5200, 8800)),
                 ("EQUIVET", "5730", "Racecourse veterinary cover", w.between(6000, 11000))]
        if d.month in (1, 4, 7, 10):
            bills.append(("MIDINSURE", "5720", "Public liability and property insurance - quarter", 46500))
        if d.month in (3, 9):
            bills.append(("TRACKPRO", "5710", "Track renovation and rail maintenance", w.between(14000, 22000)))
        for sup, acc, text, amount in bills:
            sid, spid, terms, _ = w.suppliers[sup]
            db.at(at(d, 10, 30) + timedelta(minutes=w.between(0, 200)), ACCOUNTANT)
            number = self.next_invoice_no(sup)
            inv_date = d - timedelta(days=w.between(0, 2))
            amount = Decimal(amount).quantize(Decimal("0.01"))
            iid = db.ins("financial_ap.ap_invoice", dict(entity_id=1, supplier_id=sid, po_id=None, invoice_number=number, invoice_date=inv_date,
                                                         due_date=inv_date + timedelta(days=terms), currency="USD", gross_amount=amount,
                                                         status="DRAFT"))
            db.ins("financial_ap.ap_invoice_line", dict(invoice_id=iid, line_no=1, po_line_id=None, expense_account_id=w.accounts[acc],
                                                        description="%s - %s" % (text, inv_date.strftime("%B %Y")), amount=amount,
                                                        tax_amount=Decimal("0.00")))
            self.approve_and_post(iid, number, inv_date, sup, spid, amount, [(acc, amount, Decimal("0.00"))], d, matched=False)
            w.count("supplier invoices (expense)")

    def payment_run(self, d):
        """PaymentService.payDue: every POSTED / PART_PAID invoice due within a week, paid in full from the operating account.
        Story: Prairie Feed's invoices from the last ten weeks are held (a delivery dispute) - they end the year overdue."""
        w, db = self.w, self.db
        if d >= w.win.today:
            return
        t = at(d, 14, 0)
        for inv in self.invoices:
            open_ = inv["gross"] - inv["paid"]
            if open_ <= 0 or inv["due"] > d + timedelta(days=7) or inv["date"] >= d:
                continue
            if inv["supplier"] == "PRAIRIE" and inv["date"] >= w.win.today - timedelta(days=72):
                continue
            amount = open_
            if inv["supplier"] == "TRACKPRO" and not getattr(self, "part_paid_done", False) and inv["gross"] > 10000:
                amount = half_up(open_ / 2)      # story: half now, half on completion
                self.part_paid_done = True
                w.stats["story: part-paid supplier invoice"] = inv["number"]
            t += timedelta(minutes=w.between(1, 3))
            db.at(t, ACCOUNTANT)
            ref = db.next_doc("APP", d)
            pid = db.ins("financial_ap.ap_payment", dict(invoice_id=inv["id"], payment_reference=ref, paid_on=d, amount=amount,
                                                         status="PENDING", bank_account_id=1))
            db.upd("financial_ap.ap_payment", pid, dict(status="EXECUTED"))
            inv["paid"] += amount
            status = "PAID" if inv["paid"] >= inv["gross"] else "PART_PAID"
            db.upd("financial_ap.ap_invoice", inv["id"], dict(status=status))
            db.publish("AP", "AP_PAYMENT", ref, d, amount, inv["party"], "Payment %s of %s %s" % (ref, inv["number"], inv["supplier"]),
                       credit="1100")
            w.count("supplier payments")


def _plain(q):
    return format(q.normalize(), "f")
