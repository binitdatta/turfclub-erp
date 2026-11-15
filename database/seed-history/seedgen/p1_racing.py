"""Race meetings end to end: card, prize schedule, entries, declaration, tote pools, the races, results, pool settlement,
ticket payouts and prize money - in the order and with the rules of racing-operations, wagering and prizes-settlement."""
import math
from datetime import date, datetime, timedelta
from decimal import Decimal

from .clock import at, to_utc
from .money import ZERO, UNIT, D, half_up, horse_prizes, settle, split, ticket_withholding
from .names import FEATURES, RACE_KINDS, RACE_SPONSORS
from .world import REGISTRAR, STEWARD, SYS_POOL_CLOSE, TOTE

BET_TYPES = ["WIN", "PLACE", "SHOW", "EXACTA", "TRIFECTA", "QUINELLA"]
SELECTIONS = {"WIN": 1, "PLACE": 1, "SHOW": 1, "EXACTA": 2, "QUINELLA": 2, "TRIFECTA": 3}
POOL_MIX = [("WIN", 34), ("PLACE", 13), ("SHOW", 8), ("EXACTA", 20), ("QUINELLA", 10), ("TRIFECTA", 15)]
STAKES_SINGLE = [(2, 10), (5, 18), (10, 24), (20, 20), (50, 14), (100, 8), (200, 4), (500, 2)]
STAKES_EXOTIC = [(2, 22), (4, 14), (5, 20), (10, 22), (20, 14), (50, 8)]
PLAN_PICK = {"EXACTA": 0.18, "QUINELLA": 0.12, "TRIFECTA": 0.22}
ROLES = ["JUDGE", "STARTER", "CLERK_OF_SCALES", "HANDICAPPER"]


def weighted(rnd, pairs):
    total = sum(w for _, w in pairs)
    r = rnd.uniform(0, total)
    for v, w in pairs:
        r -= w
        if r <= 0:
            return v
    return pairs[-1][0]


class Race:
    def __init__(self, rid, no, name, start, distance, surface, purse, juvenile):
        self.id, self.no, self.name, self.start = rid, no, name, start
        self.distance, self.surface, self.purse, self.juvenile = distance, surface, purse, juvenile
        self.entries = []        # dicts: id, horse, jockey, trainer, cloth, status, weight
        self.pools = {}          # bet type -> pool id
        self.tickets = {}        # bet type -> [(ticket id, number, stake, [entry ids], purchaser)]
        self.status = "SCHEDULED"
        self.results = {}        # entry id -> position (None = unplaced / DQ)
        self.planned = []        # horses picked for the field (entered over the entry window)


class Meeting:
    def __init__(self, day):
        self.day = day
        self.id = None
        self.code = None
        self.races = []
        self.status = None
        self.storm = False
        self.abandon_race = None
        self.feature = None


class Racing:
    def __init__(self, w, horses):
        self.w = w
        self.db = w.db
        self.horses = horses
        self.meetings = []
        self.by_create, self.by_open, self.by_sched, self.by_declare, self.by_pools, self.by_raceday = {}, {}, {}, {}, {}, {}
        self.by_calc, self.by_approve, self.by_pay = {}, {}, {}
        self.entry_days = {}
        self.punters = []
        self.claims = []          # big winners paid at the office later: (day, payout id, ...)
        self.longshot_done = False
        self.plan()

    # ------------------------------------------------------------------ the fixture list
    def plan(self):
        w = self.w
        s, e = w.win.start, w.win.end
        d = s + timedelta(days=5)
        storm_set = abandon_set = False
        features = list(FEATURES)
        w.rnd.shuffle(features)
        month_feature = {}
        while d <= e:
            winter = (d.month == 12 and d.day >= 21) or (d.month == 1 and d.day <= 9)
            sunday_card = d.weekday() == 6 and (d.month in (6, 7, 8) or (d.month == 9 and d.day <= 7) or (d.month == 5 and d.day >= 24))
            if not winter and w.is_open_day(d) and (d.weekday() == 5 or sunday_card):
                m = Meeting(d)
                if not storm_set and d.month == 4 and d.weekday() == 5 and d.day > 7:
                    m.storm = storm_set = True
                elif not abandon_set and d.month == 9 and d.weekday() == 5 and d.day > 7:
                    m.abandon_race = 6
                    abandon_set = True
                key = (d.year, d.month)
                if d.weekday() == 5 and key not in month_feature and features:
                    month_feature[key] = m
                    m.feature = features.pop()
                self.meetings.append(m)
            d += timedelta(days=1)
        for m in self.meetings:
            D_ = m.day
            create = max(s, D_ - timedelta(days=28))
            opened = max(create, D_ - timedelta(days=7))
            sched = max(create, D_ - timedelta(days=14))
            first_entry = max(s + timedelta(days=1), D_ - timedelta(days=10))
            last_entry = D_ - timedelta(days=3)
            self.by_create.setdefault(create, []).append(m)
            self.by_open.setdefault(opened, []).append(m)
            self.by_sched.setdefault(sched, []).append(m)
            dd = first_entry
            span = []
            while dd <= last_entry:
                span.append(dd)
                dd += timedelta(days=1)
            m.entry_span = span
            for dd in span:
                self.entry_days.setdefault(dd, []).append(m)
            self.by_declare.setdefault(D_ - timedelta(days=2), []).append(m)
            self.by_pools.setdefault(D_ - timedelta(days=1), []).append(m)
            self.by_raceday.setdefault(D_, []).append(m)
            self.by_calc.setdefault(D_ + timedelta(days=1), []).append(m)
            self.by_approve.setdefault(D_ + timedelta(days=2), []).append(m)
            self.by_pay.setdefault(D_ + timedelta(days=4), []).append(m)
        w.stats["meetings planned"] = len(self.meetings)

    def daily(self, d):
        for m in self.by_create.get(d, []):
            self.create_meeting(m)
        for m in self.by_sched.get(d, []):
            self.prize_schedules(m)
        for m in self.by_open.get(d, []):
            self.open_meeting(m)
        for m in self.entry_days.get(d, []):
            self.entries(m, d)
        for m in self.by_declare.get(d, []):
            self.declare(m, d)
        for m in self.by_pools.get(d, []):
            self.open_pools(m, d)
        for m in self.by_raceday.get(d, []):
            self.race_day(m)
        for m in self.by_calc.get(d, []):
            self.calculate_awards(m, d)
        for m in self.by_approve.get(d, []):
            self.approve_awards(m, d)
        for m in self.by_pay.get(d, []):
            self.pay_awards(m, d)
        for c in [c for c in self.claims if c[0] == d]:
            self.pay_claim(c)

    # ------------------------------------------------------------------ meeting and card
    def create_meeting(self, m):
        w, db = self.w, self.db
        create_day = max(w.win.start, m.day - timedelta(days=28))
        db.at(at(create_day, 13, 5) if create_day == w.win.start else at(create_day, 9, 30), STEWARD)
        m.code = "MAIN-%s" % m.day.strftime("%Y%m%d")
        m.id = db.ins("racing_operations.race_meeting", dict(venue_id=1, meeting_code=m.code, meeting_date=m.day, status="PLANNED"))
        m.status = "PLANNED"
        n = 7 if m.day.weekday() == 5 else 6
        juvenile_ok = 5 <= m.day.month <= 10
        for i in range(1, n + 1):
            start = datetime.combine(m.day, datetime.min.time()) + timedelta(hours=13, minutes=35 * (i - 1))
            juvenile = juvenile_ok and i == 1 and w.chance(0.6)
            if m.feature and i == n - 1:
                name, purse = m.feature, Decimal(w.pick([100000, 125000, 150000, 200000]))
                distance = w.pick([1800, 2000, 2400])
                surface = "TURF"
            else:
                kind = "Juvenile Stakes" if juvenile else w.pick([k for k in RACE_KINDS if k != "Juvenile Stakes"])
                name = "%s %s" % (w.pick(RACE_SPONSORS), kind)
                purse = Decimal(w.pick([15000, 18000, 20000, 22000, 25000, 28000, 30000, 35000, 40000, 50000]))
                distance = w.pick([1000, 1100, 1200, 1400, 1600, 1600, 1800, 2000])
                surface = w.pick(["TURF", "TURF", "DIRT", "SYNTHETIC"]) if m.day.month not in (1, 2, 3) else w.pick(["SYNTHETIC", "DIRT"])
            rid = db.ins("racing_operations.race", dict(meeting_id=m.id, race_no=i, race_name=name, scheduled_start=start,
                                                        distance_m=distance, surface=surface, purse_amount=purse, status="SCHEDULED"))
            m.races.append(Race(rid, i, name, start, distance, surface, purse, juvenile))
        w.count("race meetings")

    def open_meeting(self, m):
        w, db = self.w, self.db
        day = max(w.win.start, m.day - timedelta(days=7))
        db.at(at(day, 13, 30) if day == w.win.start else at(day, 10, 0), STEWARD)
        db.upd("racing_operations.race_meeting", m.id, dict(status="OPEN"))
        m.status = "OPEN"

    def prize_schedules(self, m):
        w, db = self.w, self.db
        day = max(w.win.start, m.day - timedelta(days=14))
        db.at(at(day, 13, 40) if day == w.win.start else at(day, 11, 15), TOTE)
        splits = [w.fee("PRIZE", "PRIZE_SPLIT_%d" % i) for i in range(1, 10) if w.fee("PRIZE", "PRIZE_SPLIT_%d" % i) is not None]
        for r in m.races:
            if sum(splits) == 100:
                amounts = split(r.purse, splits)
            else:
                amounts = [half_up(r.purse * p / 100) for p in splits]
            for pos, amount in enumerate(amounts, 1):
                db.ins("prizes_settlement.prize_schedule", dict(race_id=r.id, finish_position=pos, prize_amount=amount, currency="USD"))
            r.schedule = {pos: amount for pos, amount in enumerate(amounts, 1)}

    # ------------------------------------------------------------------ entries
    def eligible(self, h, day, juvenile):
        w = self.w
        age = day.year - h.birth.year
        if h.status != "ACTIVE" or h.active_from >= day - timedelta(days=1):
            return False
        if juvenile != (age == 2):
            return False
        if age < 2:
            return False
        if h.withdrawn_until and h.withdrawn_until > day:
            return False
        planned = getattr(h, "planned", set())
        if any(abs((p - day).days) < 10 for p in planned):
            return False
        if not w.licence_ok(h.trainer, "TRAINER", day):
            return False
        return True

    def pick_fields(self, m):
        w = self.w
        used = set()
        for r in m.races:
            pool = [h for h in w.horses.values() if h.id not in used and self.eligible(h, m.day, r.juvenile)]
            w.rnd.shuffle(pool)
            size = min(len(pool), max(5, min(14, int(w.rnd.gauss(9.5, 2)))))
            if r.purse >= 100000:
                pool.sort(key=lambda h: -h.ability)
                size = min(len(pool), 12)
            chosen = pool[:size]
            for h in chosen:
                used.add(h.id)
                if not hasattr(h, "planned"):
                    h.planned = set()
                h.planned.add(m.day)
            r.planned = chosen

    def entries(self, m, d):
        w, db = self.w, self.db
        if m.storm and False:
            return
        if d == m.entry_span[0]:
            self.pick_fields(m)
        span = m.entry_span
        idx = span.index(d)
        for r in m.races:
            # spread the field over the entry window
            todo = [h for k, h in enumerate(r.planned) if k % len(span) == idx]
            todo = [h for h in todo if h.status == "ACTIVE" and not (h.withdrawn_until and h.withdrawn_until > m.day)
                    and w.licence_ok(h.trainer, "TRAINER", m.day)]
            for k, h in enumerate(todo):
                db.at(at(d, 9, 0) + timedelta(minutes=11 * k + 3 * r.no + w.between(0, 9)), STEWARD)
                self.enter(m, r, h, d)
        # scratchings before declaration
        if d == span[-1]:
            for r in m.races:
                live = [e for e in r.entries if e["status"] == "ENTERED"]
                for e in live:
                    if len([x for x in r.entries if x["status"] == "ENTERED"]) > 5 and w.chance(0.07):
                        db.at(at(d, 16, 0) + timedelta(minutes=w.between(0, 90)), STEWARD)
                        db.upd("racing_operations.race_entry", e["id"], dict(status="SCRATCHED", draw_no=None))
                        e["status"] = "SCRATCHED"
                        w.horses[e["horse"]].planned.discard(m.day)
                        w.count("scratchings")

    def enter(self, m, r, h, d):
        w, db = self.w, self.db
        used = {e["jockey"] for e in r.entries if e["status"] != "SCRATCHED"}
        jockeys = [j for j in w.jockeys if j not in used and w.licence_ok(j, "JOCKEY", m.day)]
        if not jockeys:
            return
        # stables use "their" riders more often
        jockey = jockeys[(h.trainer + w.between(0, 3)) % len(jockeys)] if w.chance(0.5) else w.pick(jockeys)
        cloth = max([e["cloth"] for e in r.entries] + [0]) + 1
        weight = Decimal(w.between(520, 600)) / 10
        if r.juvenile:
            weight = Decimal(w.between(540, 570)) / 10
        eid = db.ins("racing_operations.race_entry", dict(race_id=r.id, horse_id=h.id, jockey_party_id=jockey, trainer_party_id=h.trainer,
                                                          saddlecloth_no=cloth, carried_weight_kg=weight, status="ENTERED"))
        r.entries.append(dict(id=eid, horse=h.id, jockey=jockey, trainer=h.trainer, cloth=cloth, status="ENTERED", weight=weight))
        fee = w.fee("RACING", "ENTRY_FEE")
        if fee:
            owner = w.main_owner(h)
            db.publish("RACING", "RACE_ENTRY_FEE", "ENT-%d" % eid, d, fee, owner,
                       "Entry fee %s in %s R%d charged to %s (ENT-%d)" % (h.name, m.code, r.no, w.parties[owner].name, eid))
        w.count("race entries")

    # ------------------------------------------------------------------ declaration, officials
    def declare(self, m, d):
        w, db = self.w, self.db
        for r in m.races:
            # the stewards fix the field first: unfit / suspended horses are scratched, riders without a licence replaced
            for e in [x for x in r.entries if x["status"] == "ENTERED"]:
                h = w.horses[e["horse"]]
                if h.status != "ACTIVE" or (h.withdrawn_until and h.withdrawn_until > m.day) or \
                        not w.licence_ok(e["trainer"], "TRAINER", m.day):
                    db.at(at(d, 10, 15), STEWARD)
                    db.upd("racing_operations.race_entry", e["id"], dict(status="SCRATCHED", draw_no=None))
                    e["status"] = "SCRATCHED"
                    h.planned.discard(m.day)
                    w.count("scratchings")
                elif not w.licence_ok(e["jockey"], "JOCKEY", m.day):
                    used = {x["jockey"] for x in r.entries if x["status"] == "ENTERED"}
                    spare = [j for j in w.jockeys if j not in used and w.licence_ok(j, "JOCKEY", m.day)]
                    if spare:
                        db.at(at(d, 10, 20), STEWARD)
                        e["jockey"] = w.pick(spare)
                        db.upd("racing_operations.race_entry", e["id"], dict(jockey_party_id=e["jockey"]))
                        w.count("rider changes")
            field = [e for e in r.entries if e["status"] == "ENTERED"]
            if len(field) < 2:
                db.at(at(d, 10, 30), STEWARD)
                self.cancel_race(m, r, d, "short field")
                continue
            db.at(at(d, 11, 0) + timedelta(minutes=4 * r.no), STEWARD)
            draws = list(range(1, len(field) + 1))
            w.rnd.shuffle(draws)
            for e, draw in zip(field, draws):
                db.upd("racing_operations.race_entry", e["id"], dict(draw_no=draw, status="DECLARED"))
                e["status"] = "DECLARED"
                e["draw"] = draw
            db.upd("racing_operations.race", r.id, dict(status="DECLARED"))
            r.status = "DECLARED"
            if r.purse > 0:
                db.publish("RACING", "PURSE_COMMITMENT", "PURSE-%d" % r.id, d, r.purse, None, "Purse committed %s R%d" % (m.code, r.no))
            # officials of the race
            db.ins("racing_operations.race_official", dict(race_id=r.id, official_party_id=w.pick(w.stewards), role_code="STEWARD"))
            others = [o for o in w.officials if o not in w.stewards and o != w.vet]
            for role, person in zip(ROLES, w.rnd.sample(others, min(len(ROLES), len(others)))):
                if role == "HANDICAPPER" and not w.chance(0.3):
                    continue
                db.ins("racing_operations.race_official", dict(race_id=r.id, official_party_id=person, role_code=role))
            db.ins("racing_operations.race_official", dict(race_id=r.id, official_party_id=w.vet, role_code="RACE_VET"))

    def cancel_race(self, m, r, d, why):
        """RaceService.doCancel: live entries SCRATCHED, race CANCELLED, PURSE_RELEASE if it was declared."""
        w, db = self.w, self.db
        was_declared = r.status == "DECLARED"
        for e in r.entries:
            if e["status"] in ("ENTERED", "DECLARED"):
                db.upd("racing_operations.race_entry", e["id"], dict(status="SCRATCHED"))
                e["status"] = "SCRATCHED"
        db.upd("racing_operations.race", r.id, dict(status="CANCELLED"))
        r.status = "CANCELLED"
        if was_declared and r.purse > 0:
            db.publish("RACING", "PURSE_RELEASE", "PURSE-REL-%d" % r.id, d, r.purse, None,
                       "Purse released %s R%d (cancelled)" % (m.code, r.no))
        w.count("races cancelled")

    def void_pools(self, m, r, when_local):
        """PoolService.autoClose -> voidLocked: every ISSUED ticket refunded (WAGER_REFUND), pool VOID."""
        w, db = self.w, self.db
        db.at(when_local, SYS_POOL_CLOSE)
        for bt, pid in r.pools.items():
            for t in r.tickets.get(bt, []):
                if t["status"] == "ISSUED":
                    self.refund(m, r, bt, t, "pool voided")
            db.upd("wagering.betting_pool", pid, dict(status="VOID", closed_at=db.now_utc.replace(microsecond=0)))
            w.count("pools voided")

    # ------------------------------------------------------------------ tote
    def open_pools(self, m, d):
        w, db = self.w, self.db
        db.at(at(d, 18, 0), TOTE)
        for r in m.races:
            if r.status != "DECLARED":
                continue
            for bt in BET_TYPES:
                take = w.fee("WAGERING", "TAKEOUT_" + bt, Decimal("16"))
                r.pools[bt] = db.ins("wagering.betting_pool", dict(race_id=r.id, bet_type=bt, currency="USD", takeout_pct=take,
                                                                   status="OPEN", opened_at=db.now_utc.replace(microsecond=0)))
                r.tickets[bt] = []
                w.count("betting pools")
        # account customers bet the evening before (online / phone / app)
        for r in m.races:
            if r.status == "DECLARED":
                for k in range(w.between(3, 8)):
                    self.sell(m, r, at(d, 18, 5) + timedelta(minutes=w.between(0, 290)), w.pick(["ONLINE", "MOBILE", "TELEPHONE"]))

    def market(self, r):
        live = [e for e in r.entries if e["status"] in ("DECLARED", "STARTED")]
        scores = [math.exp((self.w.horses[e["horse"]].ability - 60) / 9.0) for e in live]
        return live, scores

    def sell(self, m, r, when_local, channel, bet_type=None, picks=None, stake=None, purchaser=None):
        w, db = self.w, self.db
        if r.status != "DECLARED" or not r.pools:
            return None
        if picks is not None and any(e["status"] != "DECLARED" for e in picks):
            return None
        live, scores = self.market(r)
        bet_type = bet_type or weighted(w.rnd, POOL_MIX)
        n = SELECTIONS[bet_type]
        if len(live) < n:
            return None
        if picks is None and bet_type in PLAN_PICK and w.chance(PLAN_PICK[bet_type]):
            # someone reads the race right: the combination that will come in (keeps exotic pools from being all-refunded)
            plan = [e for e in self.order_plan(r) if e["status"] == "DECLARED"]
            if len(plan) >= n:
                picks = plan[:n] if bet_type != "QUINELLA" else list(reversed(plan[:n])) if w.chance(0.5) else plan[:n]
        if picks is None:
            picks = []
            pool, wts = list(live), list(scores) if bet_type not in ("PLACE", "SHOW") else [1.0] * len(live)
            for _ in range(n):
                e = w.rnd.choices(pool, weights=wts)[0]
                i = pool.index(e)
                pool.pop(i)
                wts.pop(i)
                picks.append(e)
        if stake is None:
            stake = Decimal(weighted(w.rnd, STAKES_SINGLE if n == 1 else STAKES_EXOTIC))
            if w.chance(0.02):
                stake = Decimal(w.pick([750, 1000, 1500, 2000])) if n == 1 else stake
        if purchaser is None and channel in ("ONLINE", "MOBILE", "TELEPHONE"):
            purchaser = w.pick(self.punters) if self.punters else None
        db.at(when_local, TOTE)
        number = db.next_doc("TKT", m.day)
        key = "%s-%032x" % (channel.lower(), w.rnd.getrandbits(128))
        tid = db.ins("wagering.wager_ticket", dict(pool_id=r.pools[bet_type], ticket_number=number, purchaser_party_id=purchaser,
                                                   sold_at=db.now_utc.replace(microsecond=0), stake_amount=stake.quantize(Decimal("0.01")),
                                                   currency="USD", status="ISSUED", channel=channel, idempotency_key=key))
        for order, e in enumerate(picks, 1):
            db.ins("wagering.ticket_selection", dict(ticket_id=tid, leg_no=1, selection_order=order, entry_id=e["id"]))
        sep = "/" if bet_type == "QUINELLA" else "-"
        label = sep.join(str(e["cloth"]) for e in picks)
        db.publish("WAGERING", "WAGER_HANDLE", number, m.day, stake, purchaser,
                   "Ticket %s %s R%d %s %s" % (number, m.code, r.no, bet_type, label))
        t = dict(id=tid, number=number, stake=stake.quantize(Decimal("0.01")), picks=[e["id"] for e in picks], purchaser=purchaser,
                 status="ISSUED", channel=channel)
        r.tickets[bet_type].append(t)
        w.cash_week += t["stake"]
        w.count("tickets")
        return t

    def order_plan(self, r):
        """How the race will be run (form + luck), drawn once per race the first time it is needed."""
        if not getattr(r, "plan_order", None):
            w = self.w
            perf = [(w.horses[e["horse"]].ability + w.rnd.gauss(0, 9), e) for e in r.entries if e["status"] in ("DECLARED", "ENTERED")]
            perf.sort(key=lambda x: -x[0])
            r.plan_order = [e for _, e in perf]
        return r.plan_order

    def refund(self, m, r, bt, t, reason):
        db, w = self.db, self.w
        db.upd("wagering.wager_ticket", t["id"], dict(status="REFUNDED"))
        t["status"] = "REFUNDED"
        db.publish("WAGERING", "WAGER_REFUND", t["number"] + "-RF", m.day, t["stake"], t["purchaser"],
                   "Refund %s %s R%d %s (%s)" % (t["number"], m.code, r.no, bt, reason))
        w.cash_week -= t["stake"]
        w.count("tickets refunded")

    # ------------------------------------------------------------------ race day
    def race_day(self, m):
        """Race day in time order: late scratchings, sales through the day, each race at its off, payouts at the windows."""
        import heapq
        w, db = self.w, self.db
        d = m.day
        if m.storm:
            db.at(at(d, 7, 45), STEWARD)
            for r in m.races:
                if r.status in ("SCHEDULED", "DECLARED"):
                    self.cancel_race(m, r, d, "storm")
            db.upd("racing_operations.race_meeting", m.id, dict(status="CANCELLED"))
            m.status = "CANCELLED"
            for r in m.races:
                if r.pools:
                    self.void_pools(m, r, at(d, 7, 45, 30))
            w.count("meetings cancelled")
            w.stats["story: storm-cancelled meeting"] = m.code
            for r in m.races:
                for e in r.entries:
                    w.horses[e["horse"]].planned.discard(d)
            return
        q = []
        seq = [0]

        def push(when, fn):
            seq[0] += 1
            heapq.heappush(q, (when, seq[0], fn))

        # late scratchings (vet / stewards) before the cut-off - tickets already on them are refunded at settlement
        for r in m.races:
            if r.status != "DECLARED":
                continue
            for e in [x for x in r.entries if x["status"] == "DECLARED"]:
                h = w.horses[e["horse"]]
                if h.withdrawn_until and h.withdrawn_until > d or h.status != "ACTIVE":
                    # the course vet scratches a horse that went wrong after declaration
                    db.at(at(d, 7, 50), STEWARD)
                    db.upd("racing_operations.race_entry", e["id"], dict(status="SCRATCHED", draw_no=None))
                    e["status"] = "SCRATCHED"
                    w.count("vet scratchings")
                    continue
                if w.chance(0.035):
                    when = at(d, 8, 30) + timedelta(minutes=w.between(0, 150))
                    if when < r.start - timedelta(minutes=60):
                        push(when, lambda r=r, e=e, when=when: self.late_scratch(r, e, when))
        # the tote sells on course, at kiosks and online through the day
        for r in m.races:
            if r.status != "DECLARED":
                continue
            n = int(w.rnd.gauss(34, 7) * (1.6 if r.purse >= 100000 else 1.0))
            window = int((r.start - at(d, 10, 0)).total_seconds() // 60) - 3
            for k in range(max(8, n)):
                when = at(d, 10, 0) + timedelta(minutes=w.between(0, window), seconds=w.between(0, 59))
                ch = weighted(w.rnd, [("ON_COURSE", 55), ("KIOSK", 15), ("ONLINE", 15), ("MOBILE", 12), ("TELEPHONE", 3)])
                push(when, lambda r=r, when=when, ch=ch: self.sell(m, r, when, ch))
            if r.purse >= 100000 and not self.longshot_done and d.month in (6, 7, 8):
                self.longshot_done = True
                push(r.start - timedelta(minutes=175), lambda r=r: self.longshot_setup(m, r, push))
            if m.abandon_race and r.no == m.abandon_race:
                push(r.start - timedelta(minutes=25), lambda r=r: self.abandon(m, r))
            push(r.start, lambda r=r: self.run_race(m, r, push))
        last = m.races[-1].start + timedelta(minutes=40)
        push(last, lambda: self.complete_meeting(m, last))
        while q:
            when, _, fn = heapq.heappop(q)
            fn()

    def late_scratch(self, r, e, when):
        w, db = self.w, self.db
        if r.status != "DECLARED" or e["status"] != "DECLARED":
            return
        if len([x for x in r.entries if x["status"] == "DECLARED"]) <= 4:
            return
        db.at(when, STEWARD)
        db.upd("racing_operations.race_entry", e["id"], dict(status="SCRATCHED", draw_no=None))
        e["status"] = "SCRATCHED"
        w.count("late scratchings")

    def abandon(self, m, r):
        w, db = self.w, self.db
        if r.status != "DECLARED":
            return
        when = r.start - timedelta(minutes=25)
        db.at(when, STEWARD)
        self.cancel_race(m, r, m.day, "track")
        self.void_pools(m, r, when + timedelta(seconds=30))
        w.count("races abandoned")
        w.stats["story: abandoned race"] = "%s R%d" % (m.code, r.no)

    def complete_meeting(self, m, when):
        db = self.db
        db.at(when, STEWARD)
        db.upd("racing_operations.race_meeting", m.id, dict(status="COMPLETED"))
        m.status = "COMPLETED"

    def longshot_setup(self, m, r, push):
        """Story: a $20 trifecta on three outsiders in a feature race - a five-figure payout with tax withheld."""
        w = self.w
        live, scores = self.market(r)
        if len(live) < 8:
            return
        outsiders = sorted(live, key=lambda e: w.horses[e["horse"]].ability)[:3]
        favs = sorted(live, key=lambda e: -w.horses[e["horse"]].ability)[:5]
        # the crowd piles into the favourites' trifectas
        for k in range(70):
            picks = w.rnd.sample(favs, 3)
            when = r.start - timedelta(minutes=w.between(10, 170), seconds=w.between(0, 59))
            stake = Decimal(w.pick([20, 50, 100, 200, 500]))
            push(when, lambda when=when, picks=picks, stake=stake: self.sell(m, r, when, "ON_COURSE", "TRIFECTA", picks, stake))
        lucky = w.pick(self.punters)
        when = r.start - timedelta(minutes=12)

        def lucky_sale():
            if all(e["status"] == "DECLARED" for e in outsiders):
                t = self.sell(m, r, when, "MOBILE", "TRIFECTA", outsiders, Decimal("20"), lucky)
                r.fixed_order = [e["id"] for e in outsiders]
                w.stats["story: long-shot trifecta ticket"] = t["number"]
        push(when, lucky_sale)

    def run_race(self, m, r, push):
        w, db = self.w, self.db
        d = m.day
        if r.status != "DECLARED":
            return
        runners = [e for e in r.entries if e["status"] == "DECLARED"]
        # off: STARTED; the pools close at the off
        db.at(r.start, STEWARD)
        for e in runners:
            db.upd("racing_operations.race_entry", e["id"], dict(status="STARTED"))
            e["status"] = "STARTED"
        db.upd("racing_operations.race", r.id, dict(status="RUNNING"))
        db.at(r.start + timedelta(seconds=w.between(5, 28)), SYS_POOL_CLOSE)
        for bt, pid in r.pools.items():
            db.upd("wagering.betting_pool", pid, dict(status="CLOSED", closed_at=db.now_utc.replace(microsecond=0)))
        # the running: ability + luck; dead heats, a pulled-up horse, the odd disqualification
        order = [e for e in self.order_plan(r) if e in runners]
        order += [e for e in runners if e not in order]
        fixed = getattr(r, "fixed_order", None)
        if fixed:
            first = [e for e in runners if e["id"] in fixed]
            first.sort(key=lambda e: fixed.index(e["id"]))
            order = first + [e for e in order if e["id"] not in fixed]
        pulled = [e for e in order[3:] if w.chance(0.012)]
        finishers = [e for e in order if e not in pulled]
        notes = {}
        dq = None
        if not fixed and len(finishers) > 4 and w.chance(0.03):
            dq = finishers[w.between(1, 3)]
            notes[dq["id"]] = "Disqualified - interference in the final furlong (stewards' inquiry)."
        dead_heat = (not fixed) and dq is None and len(finishers) > 3 and w.chance(0.025)
        positions = {}
        for i, e in enumerate(finishers):
            positions[e["id"]] = 1 if (dead_heat and i == 1) else i + 1
        for e in pulled:
            positions[e["id"]] = None
            notes[e["id"]] = "Pulled up."
        # provisional results (finish order as judged), then the stewards' certification
        db.at(r.start + timedelta(minutes=4), STEWARD)
        secs = r.distance / w.rnd.uniform(16.3, 16.9)
        t = int(secs * 1000)
        rows = {}
        for i, e in enumerate(finishers):
            if i > 0 and not (dead_heat and i == 1):
                t += w.between(40, 420)
            rows[e["id"]] = db.ins("racing_operations.race_result", dict(entry_id=e["id"], finish_position=positions[e["id"]],
                                                                         finish_time_ms=t, disqualified=(dq is e),
                                                                         steward_notes=notes.get(e["id"])))
        for e in pulled:
            rows[e["id"]] = db.ins("racing_operations.race_result", dict(entry_id=e["id"], finish_position=None, finish_time_ms=None,
                                                                         disqualified=False, steward_notes=notes[e["id"]]))
        final = {}
        rank = 1
        for e in finishers:
            if e is dq:
                final[e["id"]] = None
            elif dq:
                final[e["id"]] = rank
                rank += 1
            else:
                final[e["id"]] = positions[e["id"]]
        for e in pulled:
            final[e["id"]] = None
        db.at(r.start + timedelta(minutes=9), STEWARD)
        official = db.now_utc.replace(microsecond=0)
        for e in runners:
            changes = dict(official_at=official)
            if e is dq:
                changes["finish_position"] = None
            elif dq:
                changes["finish_position"] = final[e["id"]]
            db.upd("racing_operations.race_result", rows[e["id"]], changes)
            status = "DISQUALIFIED" if e is dq else "FINISHED"
            db.upd("racing_operations.race_entry", e["id"], dict(status=status))
            e["status"] = status
            h = w.horses[e["horse"]]
            h.last_run = d
            h.runs += 1
            e["owners"] = list(h.owners)
        db.upd("racing_operations.race", r.id, dict(status="OFFICIAL"))
        r.status = "OFFICIAL"
        r.results = final
        r.result_ids = rows
        r.dead_heat = dead_heat
        if dq:
            w.count("disqualifications")
        if dead_heat:
            w.count("dead heats")
        # post-race drug test of the winner(s)
        db.at(r.start + timedelta(minutes=30), REGISTRAR)
        for eid, p in final.items():
            if p == 1:
                h = w.horses[next(e["horse"] for e in runners if e["id"] == eid)]
                self.horses.medical(h.id, d, "DRUG_TEST", "Post-race sample %s R%d - clear." % (m.code, r.no), None)
        self.settle_race(m, r)
        self.ticket_payouts(m, r, push)

    # ------------------------------------------------------------------ wagering settlement
    def settle_race(self, m, r):
        w, db = self.w, self.db
        db.at(r.start + timedelta(minutes=12), TOTE)
        runners = {}
        for e in r.entries:
            runners[e["id"]] = dict(cloth=e["cloth"], position=r.results.get(e["id"]), scratched=e["status"] == "SCRATCHED")
        r.settlement = {}
        for bt in BET_TYPES:
            if bt not in r.pools:
                continue
            tickets = [t for t in r.tickets[bt] if t["status"] == "ISSUED"]
            out = settle(bt, w.fee("WAGERING", "TAKEOUT_" + bt, Decimal("16")), [(t["id"], t["stake"], t["picks"]) for t in tickets], runners)
            by_id = {t["id"]: t for t in tickets}
            for tid in out["refunded"]:
                t = by_id[tid]
                scratched = any(runners.get(e, {}).get("scratched", True) for e in t["picks"])
                self.refund(m, r, bt, t, "scratched runner" if scratched else "no ticket on the result")
            for tid, amount in out["payouts"].items():
                db.upd("wagering.wager_ticket", tid, dict(status="WON"))
                by_id[tid]["status"] = "WON"
                by_id[tid]["payout"] = amount
            for tid in out["losers"]:
                db.upd("wagering.wager_ticket", tid, dict(status="LOST"))
                by_id[tid]["status"] = "LOST"
            ref0 = db.next_doc("STL", m.day)
            sid = db.ins("wagering.pool_settlement", dict(pool_id=r.pools[bt], gross_handle=out["gross"], takeout_amount=out["takeout"],
                                                          net_pool=out["net"], settled_at=db.now_utc.replace(microsecond=0),
                                                          settlement_ref=ref0))
            for combo, stake, div in out["dividends"]:
                db.ins("wagering.winning_dividend", dict(pool_settlement_id=sid, winning_combination=combo, unit_stake=UNIT,
                                                         dividend_amount=div))
            db.upd("wagering.betting_pool", r.pools[bt], dict(status="SETTLED"))
            what = "%s R%d %s" % (m.code, r.no, bt)
            take = w.fee("WAGERING", "TAKEOUT_" + bt, Decimal("16"))
            db.publish("WAGERING", "TAKEOUT_REVENUE", ref0, m.day, out["takeout"], None,
                       "Takeout %s%% %s (%s)" % (_plain(take), what, ref0))
            db.publish("WAGERING", "DIVIDENDS_DECLARED", ref0 + "-D", m.day, out["payable"], None, "Dividends payable %s (%s)" % (what, ref0))
            breakage = out["net"] - out["payable"]
            if breakage > 0:
                db.publish("WAGERING", "BREAKAGE", ref0 + "-B", m.day, breakage, None, "Breakage %s (%s)" % (what, ref0))
            elif breakage < 0:
                db.publish("WAGERING", "MINUS_POOL", ref0 + "-M", m.day, -breakage, None, "Minus pool topped up %s (%s)" % (what, ref0))
                w.count("minus pools")
            r.settlement[bt] = out
            w.count("pools settled")

    # ------------------------------------------------------------------ ticket payouts (prizes-settlement)
    def ticket_payouts(self, m, r, push):
        w, db = self.w, self.db
        pct = w.fee("PRIZE", "TICKET_WITHHOLDING_PCT", Decimal(0))
        threshold = w.fee("PRIZE", "TICKET_WITHHOLDING_THRESHOLD", Decimal("5000"))
        odds = w.fee("PRIZE", "TICKET_WITHHOLDING_ODDS", Decimal("300"))
        db.at(r.start + timedelta(minutes=15), TOTE)
        payouts = []
        for bt in BET_TYPES:
            for t in r.tickets.get(bt, []):
                if t["status"] != "WON":
                    continue
                tax = ticket_withholding(t["payout"], t["stake"], pct, threshold, odds)
                pid = db.ins("prizes_settlement.ticket_payout", dict(ticket_id=t["id"], beneficiary_party_id=t["purchaser"],
                                                                     gross_amount=t["payout"], tax_withheld=tax,
                                                                     paid_amount=t["payout"] - tax, status="PENDING"))
                payouts.append((pid, t, tax))
                w.count("ticket payouts raised")
        last = at(m.day, 18, 45)
        for pid, t, tax in payouts:
            if tax > 0:
                # a big winner: identified, approved at once, paid at the office on Monday
                db.at(r.start + timedelta(minutes=20), TOTE)
                db.upd("prizes_settlement.ticket_payout", pid, dict(status="APPROVED"))
                self.claims.append((m.day + timedelta(days=2), pid, t, tax, m, r))
                w.stats["story: tax withheld on ticket"] = "%s payout %s tax %s" % (t["number"], t["payout"], tax)
                continue
            roll = w.rnd.random()
            if roll < 0.03:
                continue  # unclaimed - still PENDING
            when = r.start + timedelta(minutes=16 + w.between(0, max(1, int((last - r.start).total_seconds() // 60) - 16)),
                                       seconds=w.between(0, 59))
            push(when, lambda pid=pid, t=t, tax=tax, when=when, roll=roll: self.window_pay(pid, t, tax, m, r, when, roll))

    def window_pay(self, pid, t, tax, m, r, when, roll):
        self.db.at(when, TOTE)
        self.db.upd("prizes_settlement.ticket_payout", pid, dict(status="APPROVED"))
        if roll < 0.06:
            return  # approved, not collected yet
        self.pay_payout(pid, t, tax, m, r, m.day)

    def pay_payout(self, pid, t, tax, m, r, day):
        w, db = self.w, self.db
        ref = db.next_doc("PAY", day)
        db.upd("wagering.wager_ticket", t["id"], dict(status="PAID"))
        t["status"] = "PAID"
        db.upd("prizes_settlement.ticket_payout", pid, dict(status="PAID", paid_at=db.now_utc.replace(microsecond=0), payment_reference=ref))
        paid = t["payout"] - tax
        db.publish("PRIZE", "TICKET_PAYOUT", ref, day, paid, t["purchaser"], "Ticket %s paid %s R%d" % (t["number"], m.code, r.no))
        if tax > 0:
            db.publish("PRIZE", "TICKET_TAX_WITHHELD", ref + "-T", day, tax, t["purchaser"],
                       "Tax withheld on ticket %s %s R%d" % (t["number"], m.code, r.no))
        w.cash_week -= paid
        w.count("ticket payouts paid")

    def pay_claim(self, c):
        day, pid, t, tax, m, r = c
        self.db.at(at(day, 11, 20), TOTE)
        self.pay_payout(pid, t, tax, m, r, day)

    # ------------------------------------------------------------------ prize money (prizes-settlement)
    def calculate_awards(self, m, d):
        w, db = self.w, self.db
        jockey_pct = w.fee("PRIZE", "JOCKEY_SHARE_PCT", Decimal(0))
        trainer_pct = w.fee("PRIZE", "TRAINER_SHARE_PCT", Decimal(0))
        wh_pct = w.fee("PRIZE", "PRIZE_WITHHOLDING_PCT", Decimal(0))
        for r in m.races:
            if r.status != "OFFICIAL":
                continue
            db.at(at(d, 9, 30) + timedelta(minutes=6 * r.no), TOTE)
            placed = [(eid, p) for eid, p in r.results.items() if p is not None]
            prizes = horse_prizes(r.schedule, placed)
            r.awards = []
            for eid, prize in prizes.items():
                e = next(x for x in r.entries if x["id"] == eid)
                h = w.horses[e["horse"]]
                result_id = r.result_ids[eid]
                owners_part = prize
                if e["jockey"] and jockey_pct > 0:
                    j = half_up(prize * jockey_pct / 100)
                    self.award(r, result_id, e["jockey"], "JOCKEY", j, wh_pct, h)
                    owners_part -= j
                if e["trainer"] and trainer_pct > 0:
                    tr = half_up(prize * trainer_pct / 100)
                    self.award(r, result_id, e["trainer"], "TRAINER", tr, wh_pct, h)
                    owners_part -= tr
                owners = e.get("owners") or h.owners
                shares = split(owners_part, [pct for _, pct in owners])
                for (party, _), share in zip(owners, shares):
                    self.award(r, result_id, party, "OWNER", share, wh_pct, h)

    def award(self, r, result_id, party, kind, gross, wh_pct, h):
        if gross <= 0:
            return
        wh = half_up(gross * wh_pct / 100)
        aid = self.db.ins("prizes_settlement.prize_award", dict(result_id=result_id, beneficiary_party_id=party, award_type=kind,
                                                                gross_amount=gross, withholding_amount=wh, net_amount=gross - wh,
                                                                currency="USD", status="CALCULATED"))
        r.awards.append(dict(id=aid, party=party, kind=kind, gross=gross, wh=wh, net=gross - wh, horse=h.name))
        self.w.count("prize awards")

    def approve_awards(self, m, d):
        w, db = self.w, self.db
        for r in m.races:
            if r.status != "OFFICIAL" or not getattr(r, "awards", None):
                continue
            db.at(at(d, 10, 0) + timedelta(minutes=5 * r.no), TOTE)
            gross = ZERO
            wh = ZERO
            for a in r.awards:
                db.upd("prizes_settlement.prize_award", a["id"], dict(status="APPROVED"))
                gross += a["gross"]
                wh += a["wh"]
            ref = "PRZ-R%d" % r.id
            diff = gross - r.purse
            label = "%s R%d %s" % (m.code, r.no, r.name)
            if diff > 0:
                db.publish("PRIZE", "PRIZE_AWARD", ref + "-ADJ", m.day, diff, None, "Prize money above the committed purse " + label)
            elif diff < 0:
                db.publish("PRIZE", "PRIZE_UNAWARDED", ref + "-ADJ", m.day, -diff, None, "Committed purse not awarded " + label)
                w.count("purses partly unawarded")
            if wh > 0:
                db.publish("PRIZE", "TAX_WITHHELD", ref + "-WHT", m.day, wh, None, "Withholding on prize money " + label)

    def pay_awards(self, m, d):
        w, db = self.w, self.db
        for r in m.races:
            if r.status != "OFFICIAL" or not getattr(r, "awards", None):
                continue
            for a in r.awards:
                db.at(at(d, 14, 0) + timedelta(minutes=r.no, seconds=w.between(0, 59)), TOTE)
                db.upd("prizes_settlement.prize_award", a["id"], dict(status="PAID"))
                if a["net"] > 0:
                    db.publish("PRIZE", "PRIZE_PAYMENT", "PRZ-A%d" % a["id"], d, a["net"], a["party"],
                               "%s prize money %s %s R%d to %s" % (a["kind"], a["horse"], m.code, r.no, w.parties[a["party"]].name))
                w.count("prize payments")


def _plain(x):
    s = format(D(x).normalize(), "f")
    return s
