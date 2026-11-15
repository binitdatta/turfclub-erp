"""Membership (members, renewals, receipts, a suspension) and hospitality (POS bills, reservations, club events)."""
from datetime import date, datetime, timedelta
from decimal import Decimal

from .clock import add_months, at
from .money import half_up
from .world import HOSPITALITY, MEMBERDESK, SYS_MEMBER_EXPIRY, Member

PLAN_IDS = {"FULL": 1, "SOCIAL": 2, "JUNIOR": 3}
PLAN_FEE = {"FULL": Decimal("2400.00"), "SOCIAL": Decimal("900.00"), "JUNIOR": Decimal("600.00")}
PLAN_GUESTS = {"FULL": 3, "SOCIAL": 1, "JUNIOR": 1}

EXTRA_MENU = [  # outlet, sku, name, price, tax
    ("GRILL", "GR-FISH", "Beer-battered fish and chips", "24.00", "STD"),
    ("GRILL", "GR-SALAD", "Paddock salad", "15.00", "STD"),
    ("GRILL", "GR-DESSERT", "Bourbon pecan pie", "11.00", "STD"),
    ("BAR", "BR-WINE-W", "House white, glass", "12.00", "ALC"),
    ("BAR", "BR-BUBBLES", "Champagne, glass", "19.00", "ALC"),
    ("BAR", "BR-SODA", "Soft drink", "3.50", "STD"),
]

EVENT_KINDS = [("LUNCH", "Raceday Members' Luncheon", 95, 120), ("GALA", "Gala Dinner", 165, 180), ("BRUNCH", "Owners & Trainers Brunch", 55, 90),
               ("WINE", "Wine Tasting Evening", 70, 60), ("JAZZ", "Summer Jazz Night", 45, 150)]


class Club:
    def __init__(self, w, setup):
        self.w = w
        self.db = w.db
        self.setup = setup
        self.due_ids = {}        # member id -> renewal id (DUE)
        self.invoiced = []       # (renewal id, member id, invoiced day, pay day)
        self.events = []
        self.table_busy = {}     # table id -> [(start, end)]
        self.lapsing = set()
        self.punters = []

    # ------------------------------------------------------------------ go-live
    def go_live(self):
        w, db, s = self.w, self.db, self.w.win.start
        db.at(at(s, 9, 0), MEMBERDESK)
        for mid, pid, plan, number, joined, expires, status in db.q(
                "SELECT m.id, m.party_id, p.code, m.member_number, m.joined_on, m.expires_on, m.status FROM membership.club_member m "
                "JOIN membership.membership_plan p ON p.id = m.plan_id"):
            w.members[mid] = Member(mid, pid, plan, number, joined, expires, status)
        # members who joined in earlier years; their membership year runs from the joining anniversary
        persons_owning = [o for o in w.owners if w.parties[o].kind == "PERSON" and o != w.evelyn][:18]
        for i in range(int(150 * w.scale)):
            db.at(at(s, 9, 0) + timedelta(seconds=25 * i), MEMBERDESK)
            pid = persons_owning[i] if i < len(persons_owning) else self.setup.party("PERSON", w.names.person(), "MEM", "mail.example")
            plan = w.rnd.choices(["FULL", "SOCIAL", "JUNIOR"], weights=[45, 40, 15])[0]
            joined = date(w.between(2008, s.year - 1), w.between(1, 12), w.between(1, 28))
            if plan == "JUNIOR":
                joined = date(w.between(s.year - 4, s.year - 1), w.between(1, 12), w.between(1, 28))
            # end of the current membership year: next anniversary after go-live
            anniv = date(s.year, joined.month, joined.day)
            if anniv <= s:
                anniv = date(s.year + 1, joined.month, joined.day)
            expires = anniv - timedelta(days=1)
            if expires < s + timedelta(days=2):
                expires += timedelta(days=365)
            number = db.next_doc("MBR", joined)
            mid = db.ins("membership.club_member", dict(party_id=pid, plan_id=PLAN_IDS[plan], member_number=number, joined_on=joined,
                                                        expires_on=expires, status="APPLIED"))
            db.upd("membership.club_member", mid, dict(status="ACTIVE"))
            start = year_back(expires) + timedelta(days=1)
            db.ins("membership.membership_renewal", dict(member_id=mid, period_start=start, period_end=expires, fee_amount=PLAN_FEE[plan],
                                                         status="PAID"))
            w.members[mid] = Member(mid, pid, plan, number, joined, expires, "ACTIVE")
            if plan == "FULL" and w.chance(0.3):
                dep = self.setup.party("PERSON", w.names.person(), "DEP", "mail.example")
                db.ins("membership.member_dependent", dict(member_id=mid, dependent_party_id=dep,
                                                           relationship=w.pick(["SPOUSE", "PARTNER", "CHILD", "CHILD"])))
            if w.chance(0.07):
                self.lapsing.add(mid)
            w.count("members")
        # account-betting customers: members plus the public
        for i in range(40):
            w_party = self.setup.party("PERSON", w.names.person(), "CUS", "mail.example")
            self.punters.append(w_party)
        self.punters.extend([m.party_id for m in w.members.values() if m.status == "ACTIVE"][:60])
        # hospitality master data
        db.at(at(s, 10, 30), HOSPITALITY)
        for outlet, sku, name, price, tax in EXTRA_MENU:
            db.ins("hospitality.menu_item", dict(outlet_id=w.outlets[outlet], sku=sku, name=name, price=price, tax_code=tax, active=True))
        for code, oid in w.outlets.items():
            w.menu[code] = [(i, sku, Decimal(p), t) for i, sku, p, t in db.q(
                "SELECT id, sku, price, tax_code FROM hospitality.menu_item WHERE outlet_id = %s AND active", (oid,))]
            w.tables[code] = [(i, n) for i, n in db.q("SELECT id, seat_count FROM hospitality.dining_table WHERE outlet_id = %s AND active "
                                                      "ORDER BY seat_count, id", (oid,))]
        self.plan_events()
        db.commit()

    # ------------------------------------------------------------------ helpers
    def good_standing(self, m, d):
        return m.status == "ACTIVE" and m.joined <= d and (m.expires is None or m.expires >= d)

    def tax_rate(self, code):
        return self.w.fee("HOSPITALITY", "TAX_RATE_" + (code or ""), Decimal(0))

    # ------------------------------------------------------------------ daily
    def daily(self, d, race_day):
        self.expiry_job(d)
        self.membership_desk(d)
        self.events_daily(d)
        self.outlets_daily(d, race_day)

    def expiry_job(self, d):
        """RenewalService.expireLapsed at 01:15 UTC: ACTIVE members whose membership ended become EXPIRED."""
        w, db = self.w, self.db
        due = [m for m in w.members.values() if m.status == "ACTIVE" and m.expires and m.expires < d]
        if not due:
            return
        db.at_utc(datetime.combine(d, datetime.min.time()) + timedelta(hours=1, minutes=15), SYS_MEMBER_EXPIRY)
        for m in due:
            db.upd("membership.club_member", m.id, dict(status="EXPIRED"))
            m.status = "EXPIRED"
            w.count("memberships expired")

    def membership_desk(self, d):
        w, db = self.w, self.db
        if d.weekday() == 0:
            # generate renewals due (lead time RENEWAL_LEAD_DAYS), invoice them
            lead = int(w.fee("MEMBERSHIP", "RENEWAL_LEAD_DAYS", Decimal(30)))
            db.at(at(d, 9, 10), MEMBERDESK)
            for m in list(w.members.values()):
                if m.status == "ACTIVE" and m.expires and m.expires <= d + timedelta(days=lead) and m.id not in self.due_ids:
                    start = m.expires + timedelta(days=1)
                    end = date(start.year + 1, start.month, start.day) - timedelta(days=1) if not (start.month == 2 and start.day == 29) \
                        else date(start.year + 1, 2, 28)
                    rid = db.ins("membership.membership_renewal", dict(member_id=m.id, period_start=start, period_end=end,
                                                                       fee_amount=PLAN_FEE[m.plan], status="DUE"))
                    self.due_ids[m.id] = (rid, start, end)
                    w.count("renewals raised")
            db.at(at(d, 9, 40), MEMBERDESK)
            for mid, (rid, start, end) in list(self.due_ids.items()):
                m = w.members[mid]
                if mid in self.lapsing or m.status not in ("ACTIVE", "EXPIRED", "SUSPENDED"):
                    continue
                if m.expires - d > timedelta(days=21) and w.chance(0.5):
                    continue  # invoiced nearer the date
                if m.plan == "FULL" and m.joined.year <= 2010 and w.chance(0.35):
                    # honorary: waived, the membership is extended without a charge
                    db.upd("membership.membership_renewal", rid, dict(status="WAIVED"))
                    self.extend(m, end)
                    w.count("renewals waived")
                else:
                    db.upd("membership.membership_renewal", rid, dict(status="INVOICED"))
                    self.extend(m, end)
                    db.publish("MEMBERSHIP", "MEMBERSHIP_FEE", "REN-%d" % rid, d, PLAN_FEE[m.plan], m.party_id,
                               "Membership %s %s - %s %s" % (m.plan, start, end, self.label(m)))
                    pay = d + timedelta(days=w.between(2, 45))
                    self.invoiced.append((rid, mid, d, pay))
                    w.count("renewals invoiced")
                del self.due_ids[mid]
            # lapsed members who never renewed: the desk deletes the DUE renewal and cancels the membership
            for mid in list(self.lapsing):
                m = w.members[mid]
                if m.status == "EXPIRED" and m.expires and (d - m.expires).days > 30:
                    db.at(at(d, 11, 0), MEMBERDESK)
                    if mid in self.due_ids:
                        db.x("DELETE FROM membership.membership_renewal WHERE id = %s", (self.due_ids.pop(mid)[0],))
                    db.upd("membership.club_member", mid, dict(status="CANCELLED"))
                    m.status = "CANCELLED"
                    self.lapsing.discard(mid)
                    w.count("memberships cancelled")
        # receipts: members pay by cheque / transfer
        for rec in [x for x in self.invoiced if x[3] == d]:
            rid, mid, _, _ = rec
            m = w.members[mid]
            if d >= w.win.today:
                continue
            db.at(at(d, 15, 0) + timedelta(minutes=w.between(0, 90)), MEMBERDESK)
            db.upd("membership.membership_renewal", rid, dict(status="PAID"))
            db.publish("MEMBERSHIP", "MEMBERSHIP_RECEIPT", "REN-%d-P" % rid, d, PLAN_FEE[m.plan], m.party_id,
                       "Membership fee received %s (REN-%d)" % (self.label(m), rid))
            self.invoiced.remove(rec)
            w.count("membership receipts")
        # new applications (busier in spring) and activations a few days later
        rate = 0.22 if d.month in (2, 3, 4, 5) else 0.09
        if d.weekday() < 5 and w.chance(rate):
            db.at(at(d, 10, 20), MEMBERDESK)
            pid = self.setup.party("PERSON", w.names.person(), "MEM", "mail.example")
            plan = w.rnd.choices(["FULL", "SOCIAL", "JUNIOR"], weights=[30, 50, 20])[0]
            joined = d + timedelta(days=w.between(0, 10))
            number = db.next_doc("MBR", joined)
            mid = db.ins("membership.club_member", dict(party_id=pid, plan_id=PLAN_IDS[plan], member_number=number, joined_on=joined,
                                                        status="APPLIED"))
            w.members[mid] = Member(mid, pid, plan, number, joined, None, "APPLIED")
            w.members[mid].activate_on = d + timedelta(days=w.between(2, 9))
            w.count("applications")
        for m in [m for m in w.members.values() if m.status == "APPLIED" and getattr(m, "activate_on", None) == d]:
            db.at(at(d, 14, 30), MEMBERDESK)
            db.upd("membership.club_member", m.id, dict(status="ACTIVE"))
            end = date(m.joined.year + 1, m.joined.month, m.joined.day) - timedelta(days=1) if not (m.joined.month == 2 and m.joined.day == 29) \
                else date(m.joined.year + 1, 2, 28)
            rid = db.ins("membership.membership_renewal", dict(member_id=m.id, period_start=m.joined, period_end=end,
                                                               fee_amount=PLAN_FEE[m.plan], status="INVOICED"))
            db.upd("membership.club_member", m.id, dict(expires_on=end))
            m.status, m.expires = "ACTIVE", end
            db.publish("MEMBERSHIP", "MEMBERSHIP_FEE", "REN-%d" % rid, d, PLAN_FEE[m.plan], m.party_id,
                       "Membership %s %s - %s %s" % (m.plan, m.joined, end, self.label(m)))
            self.invoiced.append((rid, m.id, d, d + timedelta(days=w.between(1, 30))))
            if w.chance(0.4):
                self.punters.append(m.party_id)
            w.count("members activated")
        # story: a member suspended mid-season (conduct in the members' enclosure), reinstated six weeks later
        if d.month == 7 and d.day == 8 and not hasattr(self, "suspended"):
            cands = [m for m in w.members.values() if m.status == "ACTIVE" and m.plan == "FULL" and m.expires > d + timedelta(days=90)]
            if cands:
                m = cands[len(cands) // 2]
                db.at(at(d, 16, 10), MEMBERDESK)
                db.upd("membership.club_member", m.id, dict(status="SUSPENDED"))
                m.status = "SUSPENDED"
                self.suspended = (m, d + timedelta(days=42))
                w.stats["story: member suspended"] = "%s %s on %s" % (m.number, w.parties[m.party_id].name, d)
        if hasattr(self, "suspended") and self.suspended and self.suspended[1] == d:
            m = self.suspended[0]
            db.at(at(d, 9, 5), MEMBERDESK)
            st = "EXPIRED" if m.expires < d else "ACTIVE"
            db.upd("membership.club_member", m.id, dict(status=st))
            m.status = st
            self.suspended = None

    def extend(self, m, end):
        db = self.db
        changes = {}
        if m.expires is None or m.expires < end:
            changes["expires_on"] = end
            m.expires = end
        if m.status == "EXPIRED":
            changes["status"] = "ACTIVE"
            m.status = "ACTIVE"
        if changes:
            db.upd("membership.club_member", m.id, changes)

    def label(self, m):
        return "%s %s" % (m.number, self.w.parties[m.party_id].name)

    # ------------------------------------------------------------------ club events
    def plan_events(self):
        w = self.w
        s = w.win.start
        d = s + timedelta(days=40)
        n = 0
        while d <= w.win.end + timedelta(days=40):
            if d.weekday() == 5 and d.day <= 7:
                kind = EVENT_KINDS[0]
                self.events.append(dict(day=d, kind=kind))
            elif d.weekday() == 4 and d.day in range(15, 22) and d.month in (3, 6, 9, 12):
                self.events.append(dict(day=d, kind=EVENT_KINDS[1]))
            elif d.weekday() == 6 and d.day in range(8, 15) and d.month in (5, 8, 10):
                self.events.append(dict(day=d, kind=EVENT_KINDS[2]))
            elif d.weekday() == 3 and d.day in range(22, 29) and d.month in (2, 4, 11):
                self.events.append(dict(day=d, kind=EVENT_KINDS[3]))
            elif d.weekday() == 4 and d.day in range(1, 8) and d.month in (7, 8):
                self.events.append(dict(day=d, kind=EVENT_KINDS[4]))
            d += timedelta(days=1)
        for e in self.events:
            e["create"] = e["day"] - timedelta(days=35)
            e["publish"] = e["create"] + timedelta(days=1)
            e["code"] = "EVT-%s-%s" % (e["day"].strftime("%Y%m%d"), e["kind"][0])
        # one event is called off for poor take-up
        cands = [e for e in self.events if e["kind"][0] == "WINE" and e["day"] < w.win.end]
        if cands:
            cands[0]["cancel"] = True
        self.events = [e for e in self.events if e["create"] < w.win.today and e["code"] != "EVT-20261121-LUNCH"]

    def events_daily(self, d):
        w, db = self.w, self.db
        for e in self.events:
            kind_code, title, price, cap = e["kind"]
            start = datetime.combine(e["day"], datetime.min.time()) + timedelta(hours=11 if kind_code in ("LUNCH", "BRUNCH") else 19)
            if d == e["create"]:
                db.at(at(d, 11, 45), HOSPITALITY)
                e["id"] = db.ins("hospitality.club_event", dict(outlet_id=w.outlets["PAVILION"], event_code=e["code"], title=title,
                                                                start_at=start, end_at=start + timedelta(hours=2 if kind_code != "GALA" else 4),
                                                                capacity=cap, status="DRAFT"))
                db.ins("reference_data.fee_schedule", dict(entity_id=1, module_code="HOSPITALITY", fee_code="EVENT_" + e["code"],
                                                           description="Price per person - " + title, currency="USD", amount=Decimal(price),
                                                           active=True))
                e["bookings"] = []
                e["status"] = "DRAFT"
                e["cap"] = cap
                e["price"] = Decimal(price)
                w.count("club events")
            if "id" not in e:
                continue
            if d == e["publish"]:
                db.at(at(d, 10, 5), HOSPITALITY)
                db.upd("hospitality.club_event", e["id"], dict(status="PUBLISHED"))
                e["status"] = "PUBLISHED"
            if e["publish"] < d < e["day"] and e["status"] in ("PUBLISHED", "SOLD_OUT") and d < w.win.today:
                # bookings come in through the month
                for k in range(w.between(0, 5) if not e.get("cancel") else w.between(0, 1)):
                    if e["status"] == "PUBLISHED":
                        self.book(e, d, k)
                # confirmations
                for b in e["bookings"]:
                    if b["status"] == "PENDING" and b["confirm_on"] == d:
                        db.at(at(d, 16, 0), HOSPITALITY)
                        db.upd("hospitality.event_booking", b["id"], dict(status="CONFIRMED"))
                        b["status"] = "CONFIRMED"
                        amount = (e["price"] * b["n"]).quantize(Decimal("0.01"))
                        db.publish("HOSPITALITY", "EVENT_BOOKING", "EB-%d" % b["id"], e["day"], amount, b["party"],
                                   ("%d x %s (%s) %s" % (b["n"], title, e["code"], b["who"]))[:255])
                        w.count("event bookings confirmed")
                    elif b["status"] == "CONFIRMED" and b.get("cancel_on") == d:
                        self.cancel_booking(e, b, d)
            if e.get("cancel") and d == e["day"] - timedelta(days=6) and e["status"] in ("PUBLISHED", "SOLD_OUT"):
                db.at(at(d, 12, 0), HOSPITALITY)
                for b in e["bookings"]:
                    if b["status"] in ("PENDING", "CONFIRMED"):
                        self.cancel_booking(e, b, d)
                db.upd("hospitality.club_event", e["id"], dict(status="CANCELLED"))
                e["status"] = "CANCELLED"
                w.stats["story: club event cancelled"] = e["code"]
            if d == e["day"] + timedelta(days=1) and e["status"] in ("PUBLISHED", "SOLD_OUT") and d < w.win.today:
                db.at(at(d, 9, 30), HOSPITALITY)
                for b in e["bookings"]:
                    if b["status"] == "CONFIRMED":
                        db.upd("hospitality.event_booking", b["id"], dict(status="ATTENDED"))
                        b["status"] = "ATTENDED"
                    elif b["status"] == "PENDING":
                        db.upd("hospitality.event_booking", b["id"], dict(status="CANCELLED"))
                        b["status"] = "CANCELLED"
                db.upd("hospitality.club_event", e["id"], dict(status="COMPLETED"))
                e["status"] = "COMPLETED"

    def book(self, e, d, k):
        w, db = self.w, self.db
        booked = sum(b["n"] for b in e["bookings"] if b["status"] != "CANCELLED")
        left = e["cap"] - booked
        if left <= 0:
            return
        db.at(at(d, 10, 0) + timedelta(minutes=37 * k + w.between(0, 30)), HOSPITALITY)
        if w.chance(0.8):
            m = w.pick([m for m in w.members.values() if self.good_standing(m, d)])
            n = min(left, w.between(1, 1 + PLAN_GUESTS[m.plan]))
            bid = db.ins("hospitality.event_booking", dict(event_id=e["id"], member_id=m.id, attendees=n, status="PENDING"))
            b = dict(id=bid, n=n, party=m.party_id, who=self.label(m), status="PENDING")
        else:
            party = w.pick([o for o in w.owners if w.parties[o].kind == "ORGANIZATION"])
            n = min(left, w.between(4, 10))
            bid = db.ins("hospitality.event_booking", dict(event_id=e["id"], party_id=party, attendees=n, status="PENDING"))
            b = dict(id=bid, n=n, party=party, who=w.parties[party].name, status="PENDING")
        b["confirm_on"] = min(d + timedelta(days=w.between(0, 3)), e["day"] - timedelta(days=1))
        if w.chance(0.06):
            b["cancel_on"] = min(b["confirm_on"] + timedelta(days=w.between(1, 10)), e["day"] - timedelta(days=1))
        e["bookings"].append(b)
        w.count("event bookings")
        if booked + n >= e["cap"]:
            db.upd("hospitality.club_event", e["id"], dict(status="SOLD_OUT"))
            e["status"] = "SOLD_OUT"

    def cancel_booking(self, e, b, d):
        w, db = self.w, self.db
        db.at(at(d, 17, 15), HOSPITALITY)
        was_confirmed = b["status"] == "CONFIRMED"
        db.upd("hospitality.event_booking", b["id"], dict(status="CANCELLED"))
        b["status"] = "CANCELLED"
        if was_confirmed:
            amount = (e["price"] * b["n"]).quantize(Decimal("0.01"))
            db.publish("HOSPITALITY", "EVENT_BOOKING_CANCEL", "EB-%d-C" % b["id"], e["day"], amount, b["party"],
                       ("Cancelled %d x %s (%s) %s" % (b["n"], e["kind"][1], e["code"], b["who"]))[:255])
            w.count("event bookings cancelled")
        if e["status"] == "SOLD_OUT":
            db.upd("hospitality.club_event", e["id"], dict(status="PUBLISHED"))
            e["status"] = "PUBLISHED"

    # ------------------------------------------------------------------ outlets: reservations and POS
    def outlets_daily(self, d, race_day):
        w = self.w
        if not race_day and d.weekday() in (0, 1):
            return
        if not w.is_open_day(d):
            return
        plan = []
        if race_day:
            plan += [("GRILL", at(d, 11, 30), 135, 14), ("BAR", at(d, 11, 0), 420, 20)]
        else:
            plan += [("GRILL", at(d, 18, 0), 150, 4), ("BAR", at(d, 17, 0), 300, 3)]
        for outlet, start, span, n in plan:
            n = max(1, int(w.rnd.gauss(n, n * 0.25)))
            for k in range(n):
                when = start + timedelta(minutes=w.between(0, span))
                if outlet == "GRILL" and w.chance(0.45):
                    self.reservation_meal(d, when)
                else:
                    self.bill(d, outlet, when, None, None)

    def reservation_meal(self, d, when):
        w, db = self.w, self.db
        size = w.rnd.choices([2, 2, 3, 4, 4, 5, 6, 8], k=1)[0]
        member = None
        if w.chance(0.75):
            cands = [m for m in w.members.values() if self.good_standing(m, d)]
            member = w.pick(cands) if cands else None
        start = when.replace(minute=(when.minute // 15) * 15, second=0)
        end = start + timedelta(minutes=int(w.fee("HOSPITALITY", "RESERVATION_MINUTES", Decimal(120))))
        table = None
        for tid, seats in w.tables["GRILL"]:
            if seats >= size and all(not (s < end and e > start) for s, e in self.table_busy.get(tid, [])):
                table = tid
                break
        if table is None:
            return self.bill(d, "GRILL", when, None, member)
        booked_at = at(d - timedelta(days=w.between(0, 6)), 10, 0) + timedelta(minutes=w.between(0, 480))
        if booked_at > start - timedelta(minutes=30):
            booked_at = start - timedelta(minutes=45)
        db.at(booked_at, HOSPITALITY)
        guest = None if member else w.pick(list(w.parties))
        rid = db.ins("hospitality.reservation", dict(outlet_id=w.outlets["GRILL"], table_id=table, member_id=member.id if member else None,
                                                     guest_party_id=guest, reservation_start=start, reservation_end=end, party_size=size,
                                                     status="HELD"))
        roll = w.rnd.random()
        if roll < 0.05:
            db.at(booked_at + timedelta(hours=2), HOSPITALITY)
            db.upd("hospitality.reservation", rid, dict(status="CANCELLED"))
            return
        db.at(booked_at + timedelta(minutes=20), HOSPITALITY)
        db.upd("hospitality.reservation", rid, dict(status="CONFIRMED"))
        self.table_busy.setdefault(table, []).append((start, end))
        if roll < 0.11:
            db.at(start + timedelta(minutes=30), HOSPITALITY)
            db.upd("hospitality.reservation", rid, dict(status="NO_SHOW"))
            w.count("reservation no-shows")
            return
        db.at(start + timedelta(minutes=w.between(0, 10)), HOSPITALITY)
        db.upd("hospitality.reservation", rid, dict(status="SEATED"))
        self.bill(d, "GRILL", db_local(start + timedelta(minutes=w.between(2, 12))), rid, member, size)
        db.at(start + timedelta(minutes=w.between(70, 115)), HOSPITALITY)
        db.upd("hospitality.reservation", rid, dict(status="COMPLETED"))
        w.count("reservations")

    def bill(self, d, outlet, when, reservation_id, member, covers=1):
        w, db = self.w, self.db
        if member is None and w.chance(0.35):
            cands = [m for m in w.members.values() if self.good_standing(m, d)]
            member = w.pick(cands) if cands else None
        db.at(when, HOSPITALITY)
        number = db.next_doc("POS", d)
        oid = db.ins("hospitality.pos_order", dict(outlet_id=w.outlets[outlet], reservation_id=reservation_id,
                                                   member_id=member.id if member else None, order_number=number,
                                                   ordered_at=when.replace(microsecond=0), status="OPEN", currency="USD"))
        net = Decimal(0)
        tax = Decimal(0)
        items = w.menu[outlet]
        for k in range(w.between(1, 2 + min(covers, 4))):
            item_id, sku, price, code = w.pick(items)
            qty = Decimal(w.rnd.choices([1, 1, 1, 2, 2, 3, 4], k=1)[0] * (1 if covers < 3 else w.between(1, 2)))
            line_net = half_up(qty * price)
            line_tax = half_up(line_net * self.tax_rate(code) / 100)
            db.ins("hospitality.pos_order_line", dict(order_id=oid, menu_item_id=item_id, quantity=qty, unit_price=price, tax_amount=line_tax,
                                                      line_total=line_net + line_tax))
            net += line_net
            tax += line_tax
        if w.chance(0.015):
            db.at(when + timedelta(minutes=3), HOSPITALITY)
            db.upd("hospitality.pos_order", oid, dict(status="VOID"))
            w.count("pos orders voided")
            return
        db.at(when + timedelta(minutes=w.between(1, 6)), HOSPITALITY)
        db.upd("hospitality.pos_order", oid, dict(status="SUBMITTED"))
        db.at(when + timedelta(minutes=w.between(20, 70)), HOSPITALITY)
        on_account = member is not None and self.good_standing(member, d) and w.chance(0.7)
        db.upd("hospitality.pos_order", oid, dict(status="PAID"))
        party = member.party_id if member else None
        tender = "MEMBER_ACCOUNT" if on_account else w.pick(["CASH", "CARD", "CARD"])
        what = "%s %s (%s)" % ({"GRILL": "Paddock Grill", "BAR": "Winners Bar", "PAVILION": "Grandstand Pavilion"}[outlet], number, tender)
        if on_account:
            db.publish("HOSPITALITY", "POS_MEMBER_CHARGE", number, d, net, party, "Sales " + what)
            db.publish("HOSPITALITY", "POS_MEMBER_TAX", number + "-TAX", d, tax, party, "Sales tax " + what)
            w.count("pos member charges")
        else:
            db.publish("HOSPITALITY", "POS_SALE", number, d, net, party, "Sales " + what)
            db.publish("HOSPITALITY", "POS_SALES_TAX", number + "-TAX", d, tax, party, "Sales tax " + what)
            w.cash_week += net + tax
        w.count("pos orders")


def db_local(dt):
    return dt


def year_back(d):
    try:
        return date(d.year - 1, d.month, d.day)
    except ValueError:
        return date(d.year - 1, 2, 28)
