"""Go-live day (first day of the window): periods, accounts, calendar, people, licences, suppliers, items, opening balances."""
from datetime import date, timedelta
from decimal import Decimal

from .clock import at, days, month_end
from .money import half_up
from .names import slug
from .world import (ACCOUNTANT, BUYER, COREADMIN, REGISTRAR, STOREKEEPER, TCADMIN, Licence, Party)

NEW_ACCOUNTS = [  # code, name, type, parent code
    ("4900", "Media rights & sponsorship income", "REVENUE", "4000"),
    ("5700", "Salaries & wages", "EXPENSE", "5000"),
    ("5710", "Utilities & track maintenance", "EXPENSE", "5000"),
    ("5720", "Insurance", "EXPENSE", "5000"),
    ("5730", "Professional & veterinary services", "EXPENSE", "5000"),
]

EMPLOYEES = [  # name, title-ish salary per month
    ("Teresa Kowalski", 7800), ("Gareth Molloy", 5200), ("Ines Duarte", 4600), ("Bram de Vries", 4200), ("Kofi Mensah", 4100),
    ("Lucy Fairweather", 3900), ("Rory McKenna", 3800), ("Anika Patel", 5600), ("Jonas Berg", 3700), ("Mei Tanaka", 4400),
    ("Carlos Mendes", 3600), ("Hattie Brooks", 3500), ("Owen Price", 3500), ("Sinead Byrne", 3900), ("Tomasz Nowak", 4000),
    ("Amara Diallo", 3600), ("Felipe Rojas", 3400), ("Greta Holm", 6100), ("Darius Khan", 4300), ("Molly Quinlan", 3300),
    ("Pete Lawson", 3300), ("Yusuf Aydin", 3800), ("Clara Whitby", 4700), ("Ned Harrow", 3200), ("Rosie Calder", 3200),
]

NEW_SUPPLIERS = [  # code, name, terms, email domain, items they sell (category prefixes)
    ("HEARTLAND", "Heartland Hay Growers Co-op", 30, "heartlandhay.example"),
    ("GLVET", "Great Lakes Veterinary Supplies", 30, "glvet.example"),
    ("WINDYFOOD", "Windy City Food Service", 14, "windyfood.example"),
    ("TRACKPRO", "TrackPro Maintenance Supply", 30, "trackpro.example"),
    ("COMMONWLTH", "Commonwealth Utility Services", 21, "commonwealth-utility.example"),
    ("MIDINSURE", "Midwest Mutual Insurance", 30, "midwestmutual.example"),
    ("SECURA", "Secura Event Security", 14, "secura.example"),
    ("EQUIVET", "Equine Vets of Illinois", 30, "equinevets.example"),
]

NEW_ITEMS = [  # category, sku, description, uom, cost, reorder, supplier
    ("FEED", "FEED-ALFALFA", "Alfalfa cubes, 20 kg bag", "BAG", "21.4000", "30.000", "HEARTLAND"),
    ("FEED", "FEED-SWEET", "Sweet feed mix, 25 kg bag", "BAG", "19.9000", "30.000", "PRAIRIE"),
    ("FEED", "FEED-ELECTRO", "Electrolyte powder, 5 kg tub", "EA", "34.0000", "8.000", "GLVET"),
    ("FEED", "FEED-BEET", "Beet pulp, 20 kg bag", "BAG", "16.2500", "20.000", "PRAIRIE"),
    ("BEDDING", "BED-STRAW", "Wheat straw, small bale", "BALE", "6.4000", "80.000", "HEARTLAND"),
    ("BEDDING", "BED-PELLET", "Wood pellet bedding, 18 kg bag", "BAG", "8.9000", "40.000", "PRAIRIE"),
    ("FNB_BEV", "BEV-SODA-CASE", "Soft drinks, case of 24", "CASE", "14.5000", "12.000", "LAKESHORE"),
    ("FNB_BEV", "BEV-WATER-CASE", "Sparkling water, case of 24", "CASE", "11.0000", "10.000", "LAKESHORE"),
    ("FNB_BEV", "BEV-GIN", "London dry gin, 1 l", "BOTTLE", "22.0000", "8.000", "LAKESHORE"),
    ("FNB_BEV", "BEV-CHAMPAGNE", "Champagne, 750 ml", "BOTTLE", "31.0000", "12.000", "LAKESHORE"),
    ("FNB_BEV", "BEV-MINT", "Fresh mint, bunch", "EA", "1.8000", "20.000", "WINDYFOOD"),
    ("FNB_FOOD", "FNB-PATTY", "Beef burger patties, kg", "KG", "11.5000", "15.000", "WINDYFOOD"),
    ("FNB_FOOD", "FNB-BUNS", "Brioche buns, dozen", "EA", "5.2000", "10.000", "WINDYFOOD"),
    ("FNB_FOOD", "FNB-FRIES", "Frozen fries, kg", "KG", "2.9000", "25.000", "WINDYFOOD"),
    ("FNB_FOOD", "FNB-GREENS", "Salad greens, kg", "KG", "7.4000", "6.000", "WINDYFOOD"),
    ("FNB_FOOD", "FNB-CHIPS", "Kettle chips, case of 48", "CASE", "18.0000", "4.000", "WINDYFOOD"),
    ("STORES", "STO-HOOFOIL", "Hoof oil, 1 l", "EA", "9.5000", "10.000", "GLVET"),
    ("STORES", "STO-BANDAGE", "Exercise bandages, set of 4", "EA", "12.0000", "12.000", "GLVET"),
    ("STORES", "STO-FLYSPRAY", "Fly spray, 1 l", "EA", "8.7500", "15.000", "GLVET"),
    ("STORES", "STO-PAINT", "Rail paint, white, 10 l", "EA", "46.0000", "4.000", "TRACKPRO"),
    ("STORES", "STO-ROPE", "Lead ropes", "EA", "6.5000", "20.000", "TRACKPRO"),
    ("STORES", "STO-HARROW", "Harrow tines", "EA", "3.4000", "40.000", "TRACKPRO"),
]

# existing (seed) items -> the supplier they are bought from
SEED_ITEM_SUPPLIER = {"BED-SHAVINGS": "PRAIRIE", "FEED-HAY": "HEARTLAND", "FEED-OATS-25": "PRAIRIE", "BEV-BEER-CASE": "LAKESHORE",
                      "BEV-BOURBON": "LAKESHORE", "BEV-RED-BTL": "LAKESHORE", "FNB-RIBEYE": "WINDYFOOD", "FNB-SALMON": "WINDYFOOD",
                      "STO-BULB": "TRACKPRO", "STO-RAKE": "TRACKPRO"}

# weekly consumption per item (issues) and the location it lives at
USAGE = {"FEED": ("FEED-BARN", 1.0), "BEDDING": ("FEED-BARN", 1.0), "FNB_BEV": ("CELLAR", 1.0), "FNB_FOOD": ("KITCHEN", 1.0),
         "STORES": ("STORES", 1.0)}


class Setup:
    def __init__(self, w):
        self.w = w
        self.db = w.db
        self.ref_seq = {}

    # ------------------------------------------------------------------ helpers
    def next_ref(self, prefix):
        if prefix not in self.ref_seq:
            last = self.db.one("SELECT MAX(CAST(SUBSTRING(external_ref, %s) AS UNSIGNED)) FROM enterprise_core.party "
                               "WHERE external_ref LIKE %s", (len(prefix) + 2, prefix + "-%"))
            self.ref_seq[prefix] = int(last or 0)
        self.ref_seq[prefix] += 1
        return "%s-%04d" % (prefix, self.ref_seq[prefix])

    def party(self, kind, name, prefix, domain, phone=True):
        w, db = self.w, self.db
        email = ("%s@%s" % (slug(name), domain)) if kind == "PERSON" else ("office@%s.example" % slug(name.split()[0]))
        pid = db.ins("enterprise_core.party", dict(party_type=kind, display_name=name, external_ref=self.next_ref(prefix),
                                                   email=email, phone=("+1 312 555 %04d" % w.between(1000, 9999)) if phone else None,
                                                   status="ACTIVE"))
        w.parties[pid] = Party(pid, name, kind, email)
        return pid

    def address(self, party_id, kind, line1, city, region, postal, primary=True):
        self.db.ins("enterprise_core.party_address", dict(party_id=party_id, address_type=kind, line1=line1, city=city, region=region,
                                                          postal_code=postal, country_code="US", is_primary=primary))

    # ------------------------------------------------------------------ go-live
    def run(self):
        w, db = self.w, self.db
        s = w.win.start
        w.load_reference()
        for pid, name, kind, email in db.q("SELECT id, display_name, party_type, email FROM enterprise_core.party"):
            w.parties[pid] = Party(pid, name, kind, email)
            w.names.used_people.add(name)

        db.at(at(s, 7, 30), ACCOUNTANT)
        self.periods()
        self.accounts()
        db.at(at(s, 7, 50), COREADMIN)
        self.calendar()
        self.employees()
        db.at(at(s, 8, 30), REGISTRAR)
        self.participants()
        db.at(at(s, 9, 40), BUYER)
        self.suppliers()
        db.at(at(s, 10, 10), STOREKEEPER)
        self.items()
        self.opening_stock()
        db.commit()
        db.at(at(s, 11, 0), ACCOUNTANT)
        self.opening_journals()

    def periods(self):
        db, w = self.db, self.w
        have = {r[0] for r in db.q("SELECT period_code FROM financial_gl.fiscal_period WHERE entity_id = 1")}
        d = w.win.start.replace(day=1)
        last = month_end(w.win.today + timedelta(days=62))
        while d <= last:
            code = "%04d-%02d" % (d.year, d.month)
            if code not in have:
                db.ins("financial_gl.fiscal_period", dict(entity_id=1, period_code=code, start_date=d, end_date=month_end(d), status="OPEN"))
                w.count("fiscal periods added")
            d = month_end(d) + timedelta(days=1)

    def accounts(self):
        db, w = self.db, self.w
        for code, name, kind, parent in NEW_ACCOUNTS:
            if code in w.accounts:
                continue
            w.accounts[code] = db.ins("financial_gl.gl_account", dict(entity_id=1, account_code=code, name=name, account_type=kind,
                                                                      parent_account_id=w.accounts[parent], allow_posting=True, active=True))

    def calendar(self):
        db, w = self.db, self.w
        have = {(v, d) for v, d in db.q("SELECT venue_id, business_date FROM enterprise_core.business_calendar")}
        for venue in (1, 2):
            for d in days(w.win.start, w.win.today + timedelta(days=60)):
                if (venue, d) in have:
                    continue
                open_ = w.is_open_day(d)
                note = None if open_ else ("Christmas Day - closed" if d.month == 12 else "New Year's Day - closed")
                db.ins("enterprise_core.business_calendar", dict(venue_id=venue, business_date=d, is_open=open_, notes=note))
                w.count("calendar days")

    def employees(self):
        db, w = self.db, self.w
        for pid, sal in ((1, 9500), (2, 8200), (3, 6400)):
            w.employees.append((pid, Decimal(sal)))
        n = int(db.one("SELECT COUNT(*) FROM enterprise_core.employee"))
        for name, salary in EMPLOYEES:
            w.names.used_people.add(name)
            pid = self.party("PERSON", name, "EMP", "rstc.example")
            n += 1
            start = date(w.between(2012, 2025), w.between(1, 12), w.between(1, 28))
            if start >= w.win.start:
                start = w.win.start - timedelta(days=w.between(30, 400))
            db.ins("enterprise_core.employee", dict(party_id=pid, entity_id=1, employee_no="EMP-%04d" % n, start_date=start, status="ACTIVE"))
            w.employees.append((pid, Decimal(salary)))

    # ------------------------------------------------------------------ participants
    def participants(self):
        db, w = self.db, self.w
        # existing (seed) participants
        w.jockeys = [4, 5, 12]
        w.trainers = [6]
        w.owners = [7, 11]
        w.officials = [2]
        w.stewards = [2]
        for lid, pid, kind, vf, vt, st in db.q("SELECT id, party_id, license_type, valid_from, valid_to, status FROM racing_participants.participant_license"):
            w.licences.append(Licence(lid, pid, kind, vf, vt, st))
        streets = ["Paddock Road", "Stable Lane", "Bridle Way", "Fox Run", "Meadow Drive", "Mill Road", "Prairie Avenue", "Oak Street"]
        towns = [("Joliet", "60431"), ("Aurora", "60505"), ("Naperville", "60540"), ("Elgin", "60120"), ("Oak Brook", "60523"),
                 ("Evanston", "60201"), ("Wheaton", "60187"), ("Lockport", "60441")]
        for _ in range(19):
            w.jockeys.append(self.party("PERSON", w.names.person(), "JKY", "riders.example"))
        for _ in range(13):
            pid = self.party("PERSON", w.names.person(), "TRN", "stables.example")
            town = w.pick(towns)
            self.address(pid, "STABLE", "%d %s" % (w.between(10, 990), w.pick(streets)), town[0], "IL", town[1])
            w.trainers.append(pid)
        for i in range(76):
            org = i % 4 == 0
            pid = self.party("ORGANIZATION" if org else "PERSON", w.names.org() if org else w.names.person(), "OWN", "owners.example")
            town = w.pick(towns)
            self.address(pid, "REGISTERED" if org else "HOME", "%d %s" % (w.between(10, 990), w.pick(streets)), town[0], "IL", town[1])
            w.owners.append(pid)
        for _ in range(6):
            w.officials.append(self.party("PERSON", w.names.person(), "OFF", "rstc.example"))
        w.stewards = [2, w.officials[1], w.officials[2]]
        w.officials.append(w.vet)
        # licences of the current licensing year for everyone who needs one today
        year_end = date(w.win.start.year, 12, 31)
        year_start = date(w.win.start.year, 1, 1)
        for pid in w.jockeys:
            self.licence(pid, "JOCKEY", year_start, year_end, w.win.start)
        for pid in w.trainers:
            self.licence(pid, "TRAINER", year_start, year_end, w.win.start)
        for pid in w.owners:
            self.licence(pid, "OWNER", year_start, year_end, w.win.start)
        for pid in w.officials:
            self.licence(pid, "OFFICIAL", year_start, year_end, w.win.start)
        # retained jockeys (Stage 3 contracts): base fee posted once
        for pid in w.jockeys[3:6]:
            self.contract(pid, w.win.start, w.win.start + timedelta(days=364), Decimal("12000.00"))

    LICENCE_AUTH = {"JOCKEY": ("STATE_RACING_BOARD", "JL"), "TRAINER": ("STATE_RACING_BOARD", "TL"),
                    "OWNER": ("RSTC_STEWARDS", "OWN"), "OFFICIAL": ("RSTC_STEWARDS", "OFF")}

    def licence(self, pid, kind, vf, vt, today, force_no=None):
        """LicenceService.save: a new ACTIVE licence posts LICENCE_FEE (LIC-<id>, today, party)."""
        db, w = self.db, self.w
        if vt < today:
            return None
        if any(l.party_id == pid and l.kind == kind and l.status == "ACTIVE" and l.valid_from <= vt and vf <= l.valid_to
               for l in w.licences):
            return None
        auth, prefix = self.LICENCE_AUTH[kind]
        key = (auth, prefix, vf.year)
        self.ref_seq[key] = self.ref_seq.get(key, 100) + 1
        no = force_no or "%s-%d-%04d" % (prefix, vf.year, self.ref_seq[key])
        lid = db.ins("racing_participants.participant_license", dict(party_id=pid, license_type=kind, license_no=no,
                                                                     issuing_authority=auth, valid_from=vf, valid_to=vt, status="ACTIVE"))
        w.licences.append(Licence(lid, pid, kind, vf, vt, "ACTIVE"))
        fee = w.fee("PARTICIPANT", "LICENCE_" + kind)
        if fee:
            label = {"JOCKEY": "Jockey", "TRAINER": "Trainer", "OWNER": "Owner", "OFFICIAL": "Official"}[kind]
            db.publish("PARTICIPANT", "LICENCE_FEE", "LIC-%d" % lid, today, fee, pid,
                       "%s licence %s - %s" % (label, no, w.parties[pid].name))
        w.count("licences")
        return lid

    def contract(self, pid, start, end, fee):
        db, w = self.db, self.w
        cid = db.ins("racing_participants.jockey_contract", dict(jockey_party_id=pid, entity_id=1, start_date=start, end_date=end,
                                                                 base_fee=fee, currency="USD"))
        db.publish("PARTICIPANT", "JOCKEY_CONTRACT_FEE", "JCT-%d" % cid, w.win.start, fee, pid,
                   "Jockey contract JCT-%d - %s" % (cid, w.parties[pid].name))

    # ------------------------------------------------------------------ purchasing master data
    def suppliers(self):
        db, w = self.db, self.w
        for sid, pid, code, terms, status in db.q("SELECT id, party_id, supplier_code, payment_terms_days, status FROM procurement.supplier"):
            w.suppliers[code] = (sid, pid, terms, status)
        for code, name, terms, domain in NEW_SUPPLIERS:
            pid = db.ins("enterprise_core.party", dict(party_type="ORGANIZATION", display_name=name, external_ref=self.next_ref("SUP"),
                                                       email="accounts@" + domain, phone="+1 630 555 %04d" % w.between(1000, 9999),
                                                       status="ACTIVE"))
            w.parties[pid] = Party(pid, name, "ORGANIZATION")
            self.address(pid, "BILLING", "%d Industrial Parkway" % w.between(100, 9000), w.pick(["Joliet", "Aurora", "Elgin", "Rockford"]),
                         "IL", "60%03d" % w.between(100, 999))
            sid = db.ins("procurement.supplier", dict(party_id=pid, supplier_code=code, payment_terms_days=terms,
                                                      tax_identifier="US-%02d-%07d" % (w.between(10, 99), w.between(1000000, 9999999)),
                                                      status="PENDING"))
            db.upd("procurement.supplier", sid, dict(status="ACTIVE"))
            w.suppliers[code] = (sid, pid, terms, "ACTIVE")

    def items(self):
        db, w = self.db, self.w
        cats = {c: i for c, i in db.q("SELECT code, id FROM inventory.item_category")}
        for iid, sku, cat, cost, reorder, uom, desc in db.q(
                "SELECT i.id, i.sku, c.code, i.standard_cost, i.reorder_point, i.uom, i.description FROM inventory.inventory_item i "
                "JOIN inventory.item_category c ON c.id = i.category_id"):
            w.items[sku] = dict(id=iid, sku=sku, cat=cat, cost=Decimal(cost), reorder=Decimal(reorder), uom=uom, desc=desc,
                                supplier=SEED_ITEM_SUPPLIER.get(sku, "PRAIRIE"))
        for cat, sku, desc, uom, cost, reorder, sup in NEW_ITEMS:
            iid = db.ins("inventory.inventory_item", dict(category_id=cats[cat], sku=sku, description=desc, uom=uom, standard_cost=cost,
                                                          reorder_point=reorder, is_active=True))
            w.items[sku] = dict(id=iid, sku=sku, cat=cat, cost=Decimal(cost), reorder=Decimal(reorder), uom=uom, desc=desc, supplier=sup)
        for it in w.items.values():
            it["loc"] = USAGE[it["cat"]][0]
            # weekly use ~ reorder point / 2 so stock turns over every few weeks
            it["weekly"] = max(Decimal(1), (it["reorder"] / 2).quantize(Decimal(1)))

    def opening_stock(self):
        """Opening balances as the Stage 7 seed does them: ADJUSTMENT gains, reference OPENING, no accounting event
        (the value goes in with the opening journal)."""
        db, w = self.db, self.w
        self.opening_value = {}
        self.opening_qty = {}
        for it in w.items.values():
            qty = (it["reorder"] * Decimal("2.2")).quantize(Decimal(1))
            self.opening_qty[it["sku"]] = qty
            db.ins("inventory.stock_movement", dict(item_id=it["id"], to_location_id=w.locations[it["loc"]], movement_type="ADJUSTMENT",
                                                    quantity=qty, reference_type="OPENING", moved_at=at(w.win.start, 10, 10),
                                                    unit_cost=it["cost"]))
            gl = {"FEED": "1300", "BEDDING": "1300", "FNB_BEV": "1310", "FNB_FOOD": "1310"}.get(it["cat"], "1320")
            self.opening_value[gl] = self.opening_value.get(gl, Decimal(0)) + half_up(qty * it["cost"])
            w.count("stock movements")

    def opening_journals(self):
        w = self.w
        lines = [("1100", Decimal("2400000.00"), None, "Opening balance - operating account"),
                 ("1110", Decimal("60000.00"), None, "Opening balance - tote and outlet floats")]
        for gl, v in sorted(self.opening_value.items()):
            lines.append((gl, v, None, "Opening stock valuation"))
        total = sum(l[1] for l in lines)
        lines.append(("3200", None, total, "Opening balance equity"))
        manual_journal(w, w.win.start, "OPENING-BALANCES", lines)


def manual_journal(w, day, reference, lines):
    """JournalService.saveManual + post: DRAFT journal (JNL number, source GL) then CALL post_journal as the acting user.
    lines: [(account_code, debit or None, credit or None, description[, party_id])]"""
    db = w.db
    period = db.one("SELECT id FROM financial_gl.fiscal_period WHERE entity_id = 1 AND %s BETWEEN start_date AND end_date", (day,))
    jno = db.next_doc("JNL", day)
    jid = db.ins("financial_gl.journal", dict(entity_id=1, period_id=period, journal_no=jno, journal_date=day, currency="USD",
                                              source_module="GL", source_reference=reference, status="DRAFT"))
    for i, line in enumerate(lines, 1):
        code, dr, cr, text = line[:4]
        party = line[4] if len(line) > 4 else None
        db.ins("financial_gl.journal_line", dict(journal_id=jid, line_no=i, account_id=w.accounts[code], description=text[:255],
                                                 debit=dr or 0, credit=cr or 0, party_id=party))
    db.commit()
    db.x("CALL financial_gl.post_journal(%s, %s)", (jid, db.actor))
    db.commit()
    w.count("manual journals")
    return jid, jno
