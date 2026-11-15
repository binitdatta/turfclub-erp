"""Phase 1 - twelve months of business in every module, one simulated day at a time.
Money movements are written only as PENDING accounting events; the services' outbox relays post them to the GL."""
import json
import time
from datetime import date, datetime, timedelta

from .clock import at, days
from .p1_club import Club
from .p1_finance import Finance
from .p1_horses import Horses
from .p1_racing import Racing
from .p1_setup import Setup
from .p1_supply import Supply
from .world import COREADMIN, REGISTRAR, STEWARD, SYS_LICENCE_EXPIRY, World


class People:
    """Licensing year, a suspension, a new apprentice; a change of address in Core."""

    def __init__(self, w, setup):
        self.w = w
        self.db = w.db
        self.setup = setup
        self.suspended = None

    def daily(self, d):
        w, db = self.w, self.db
        # LicenceService.nightlyExpiry at 01:05 UTC
        due = [l for l in w.licences if l.status == "ACTIVE" and l.valid_to < d]
        if due:
            db.at_utc(datetime.combine(d, datetime.min.time()) + timedelta(hours=1, minutes=5), SYS_LICENCE_EXPIRY)
            for l in due:
                db.upd("racing_participants.participant_license", l.id, dict(status="EXPIRED"))
                l.status = "EXPIRED"
                w.count("licences expired")
        # next year's licences are issued in mid-December (valid 1 January - 31 December)
        if d.month == 12 and 8 <= d.day <= 16 and d.weekday() < 5:
            people = [(p, "JOCKEY") for p in w.jockeys] + [(p, "TRAINER") for p in w.trainers] + \
                     [(p, "OWNER") for p in w.owners] + [(p, "OFFICIAL") for p in w.officials]
            todo = [x for i, x in enumerate(people) if i % 5 == (d.day % 5)]
            t = at(d, 9, 0)
            for pid, kind in todo:
                t += timedelta(minutes=w.between(1, 4))
                db.at(t, REGISTRAR)
                self.setup.licence(pid, kind, date(d.year + 1, 1, 1), date(d.year + 1, 12, 31), d)
        if d.month == 12 and d.day == 18:
            # anyone missed catches up before the holidays
            for pid, kind in [(p, "JOCKEY") for p in w.jockeys] + [(p, "TRAINER") for p in w.trainers] + \
                             [(p, "OFFICIAL") for p in w.officials]:
                if not w.licence_ok(pid, kind, date(d.year + 1, 1, 15)):
                    db.at(at(d, 16, 0), REGISTRAR)
                    self.setup.licence(pid, kind, date(d.year + 1, 1, 1), date(d.year + 1, 12, 31), d)
        # story: a jockey's licence suspended by the stewards for three weeks (careless riding)
        if d.month == 6 and d.day == 9:
            cands = [l for l in w.licences if l.kind == "JOCKEY" and l.status == "ACTIVE" and l.valid_from <= d <= l.valid_to
                     and l.party_id in w.jockeys[3:]]
            if cands:
                l = cands[1 % len(cands)]
                db.at(at(d, 17, 30), REGISTRAR)
                db.upd("racing_participants.participant_license", l.id, dict(status="SUSPENDED"))
                l.status = "SUSPENDED"
                self.suspended = (l, d + timedelta(days=21))
                w.stats["story: jockey licence suspended"] = "%s from %s" % (w.parties[l.party_id].name, d)
        if self.suspended and self.suspended[1] == d:
            l = self.suspended[0]
            db.at(at(d, 8, 30), REGISTRAR)
            db.upd("racing_participants.participant_license", l.id, dict(status="ACTIVE"))
            l.status = "ACTIVE"
            self.suspended = None
        # an apprentice joins in the spring
        if d.month == 4 and d.day == 14:
            db.at(at(d, 10, 0), REGISTRAR)
            pid = self.setup.party("PERSON", w.names.person(), "JKY", "riders.example")
            self.setup.licence(pid, "JOCKEY", d, date(d.year, 12, 31), d)
            w.jockeys.append(pid)
            w.stats["story: apprentice jockey"] = w.parties[pid].name
        # Blue Ridge Bloodstock moves office
        if d.month == 5 and d.day == 12:
            db.at(at(d, 14, 45), COREADMIN)
            old = db.q("SELECT id FROM enterprise_core.party_address WHERE party_id = %s AND is_primary", (w.blue_ridge,))
            for (aid,) in old:
                db.upd("enterprise_core.party_address", aid, dict(is_primary=False))
            self.setup.address(w.blue_ridge, "REGISTERED", "1200 N Lake Shore Drive, Suite 800", "Chicago", "IL", "60610")
            db.upd("enterprise_core.party", w.blue_ridge, dict(phone="+1 312 555 0190", email="accounts@blueridge.example"))
            w.stats["story: Blue Ridge address change"] = str(d)


def run(db, today, seed=20261114, scale=1.0, storage_root=None, log=print):
    started = time.time()
    w = World(db, today, seed=seed, scale=scale, storage_root=storage_root)
    log("History window %s .. %s (today %s), seed %s" % (w.win.start, w.win.end, today, seed))
    setup = Setup(w)
    setup.run()
    horses = Horses(w, setup)
    horses.go_live()
    club = Club(w, setup)
    club.go_live()
    racing = Racing(w, horses)
    racing.punters = club.punters
    supply = Supply(w)
    supply.go_live(setup.opening_qty)
    finance = Finance(w)
    people = People(w, setup)
    db.commit()
    log("Go-live done: %d horses, %d members, %d owners, %d jockeys" % (len(w.horses), len(w.members), len(w.owners), len(w.jockeys)))
    month = None
    for d in days(w.win.start, w.win.end):
        if d.month != month:
            month = d.month
            log("  %s  (%d outbox events so far)" % (d.strftime("%B %Y"), db.outbox_count))
        if d != w.win.start:
            people.daily(d)
            horses.daily(d)
        racing.daily(d)
        race_day = any(m.status != "CANCELLED" for m in racing.by_raceday.get(d, []))
        club.daily(d, race_day)
        supply.daily(d)
        finance.daily(d)
        db.commit()
    db.real_time()
    db.commit()
    w.stats["outbox events written"] = db.outbox_count
    w.stats["seconds"] = round(time.time() - started, 1)
    return w
