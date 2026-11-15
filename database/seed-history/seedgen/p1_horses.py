"""Horse registry and trainer assignments: registrations through the year, documents, vet records, sales, stable moves."""
import hashlib
import os
from datetime import date, datetime, timedelta
from decimal import Decimal

from .clock import at
from .world import REGISTRAR, Horse

COLORS = ["BAY", "BAY", "BAY", "CHESTNUT", "CHESTNUT", "BROWN", "GREY", "BLACK", "ROAN"]
COUNTRIES = ["US"] * 14 + ["IE", "GB", "FR", "AU", "CA", "JP"]
VETS = ["Dr. Helena Voss", "Dr. Marcus Achebe"]


def tiny_pdf(title, lines):
    """A small valid one-page PDF (so downloads and the SHA-256 check work in the UI)."""
    text = "BT /F1 16 Tf 60 760 Td (%s) Tj ET " % title.replace("(", "[").replace(")", "]")
    y = 730
    for l in lines:
        text += "BT /F1 11 Tf 60 %d Td (%s) Tj ET " % (y, l.replace("(", "[").replace(")", "]"))
        y -= 18
    objs = ["<< /Type /Catalog /Pages 2 0 R >>", "<< /Type /Pages /Kids [3 0 R] /Count 1 >>",
            "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 612 792] /Contents 4 0 R /Resources << /Font << /F1 5 0 R >> >> >>",
            "<< /Length %d >>\nstream\n%s\nendstream" % (len(text), text), "<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>"]
    out = b"%PDF-1.4\n"
    offsets = []
    for i, o in enumerate(objs, 1):
        offsets.append(len(out))
        out += ("%d 0 obj\n%s\nendobj\n" % (i, o)).encode("latin-1")
    xref = len(out)
    out += ("xref\n0 %d\n0000000000 65535 f \n" % (len(objs) + 1)).encode()
    for off in offsets:
        out += ("%010d 00000 n \n" % off).encode()
    out += ("trailer\n<< /Size %d /Root 1 0 R >>\nstartxref\n%d\n%%%%EOF\n" % (len(objs) + 1, xref)).encode()
    return out


class Horses:
    def __init__(self, w, setup):
        self.w = w
        self.db = w.db
        self.setup = setup
        self.reg_seq = int(self.db.one("SELECT MAX(CAST(SUBSTRING(registration_no, 8) AS UNSIGNED)) FROM horse_registry.horse "
                                       "WHERE registration_no LIKE 'RSTC-H-%%'") or 0)
        self.vets = [w.vet]
        self.plan = {}      # date -> number of new horses to register that day
        self.assign_ids = {}

    # ------------------------------------------------------------------ go-live
    def go_live(self):
        w, db, s = self.w, self.db, self.w.win.start
        db.at(at(s, 8, 40), REGISTRAR)
        for name in VETS:
            self.vets.append(self.setup.party("PERSON", name, "VET", "equinevets.example"))
        # seeded horses: bring them into the simulation (they already have owners; trainer from 2026-01-01 in the seed)
        for hid, name, reg, sex, birth, status in db.q("SELECT id, registered_name, registration_no, sex, birth_date, status FROM horse_registry.horse"):
            w.names.used_horses.add(name)
            owners = [(p, Decimal(pct)) for p, pct in db.q("SELECT owner_party_id, ownership_pct FROM horse_registry.horse_ownership "
                                                            "WHERE horse_id = %s AND effective_to IS NULL", (hid,))]
            h = Horse(hid, name, reg, sex, birth, ability=w.rnd.gauss(60, 8), owners=owners, status=status, active_from=s)
            first = db.one("SELECT MIN(start_date) FROM racing_participants.horse_trainer_assignment WHERE horse_id = %s", (hid,))
            if first and first > s:
                # the seed assigns Hannah Whitfield from the new year; she trained them before that too
                db.ins("racing_participants.horse_trainer_assignment", dict(horse_id=hid, trainer_party_id=6, start_date=s - timedelta(days=200),
                                                                            end_date=first - timedelta(days=1)))
            h.trainer = 6
            if status == "ACTIVE" and birth.year <= s.year - 2:
                w.horses[hid] = h
        # breeding stock (sires / dams), then the racing string
        for i in range(6):
            self.register(s, sex="HORSE", birth=date(w.between(2006, 2013), w.between(1, 5), w.between(1, 28)), stud=True)
        for i in range(10):
            self.register(s, sex="MARE", birth=date(w.between(2008, 2015), w.between(1, 5), w.between(1, 28)), stud=True)
        n = int(150 * w.scale)
        for i in range(n):
            db.at(at(s, 8, 45) + timedelta(seconds=40 * i), REGISTRAR)
            self.register(s)
        # new horses through the year: the juvenile crop in Jan-Apr, purchases and imports every month
        for i in range(int(150 * w.scale)):
            if i < 60:
                d = date(s.year + 1, 1, 6) + timedelta(days=w.between(0, 110))
            else:
                d = s + timedelta(days=w.between(10, 350))
            if w.win.contains(d) and d.weekday() < 5:
                self.plan[d] = self.plan.get(d, 0) + 1
        db.commit()

    # ------------------------------------------------------------------ one horse
    def register(self, day, sex=None, birth=None, stud=False, juvenile=False):
        w, db = self.w, self.db
        if birth is None:
            if juvenile:
                birth = date(day.year - 2, w.between(1, 5), w.between(1, 28))
            else:
                birth = date(w.between(day.year - 8, day.year - 3), w.between(1, 5), w.between(1, 28))
        age = day.year - birth.year
        if sex is None:
            sex = w.pick(["COLT", "FILLY"]) if age <= 3 else w.pick(["GELDING", "GELDING", "MARE", "HORSE"])
        sire = dam = None
        if not stud and w.sires and w.chance(0.55):
            sire = w.pick(w.sires)
            dam = w.pick(w.dams)
        self.reg_seq += 1
        reg = "RSTC-H-%04d" % self.reg_seq
        name = w.names.horse()
        hid = db.ins("horse_registry.horse", dict(registration_no=reg, registered_name=name, birth_date=birth, sex=sex,
                                                  breed="THOROUGHBRED", color=w.pick(COLORS), sire_id=sire, dam_id=dam,
                                                  country_of_birth=w.pick(COUNTRIES), status="PENDING"))
        # owners: a single owner, a partnership or a small syndicate; Blue Ridge Bloodstock is the biggest stable
        r = w.rnd.random()
        if r < 0.12:
            first = w.blue_ridge
        else:
            first = w.pick(w.owners)
        if r < 0.70:
            split = [(first, Decimal("100"))]
        elif r < 0.90:
            other = w.pick([o for o in w.owners if o != first])
            pct = w.pick([Decimal("60"), Decimal("50"), Decimal("75")])
            split = [(first, pct), (other, Decimal("100") - pct)]
        else:
            o2, o3 = w.rnd.sample([o for o in w.owners if o != first], 2)
            split = [(first, Decimal("40")), (o2, Decimal("35")), (o3, Decimal("25"))]
        bought = day - timedelta(days=w.between(0, 700)) if not juvenile else day - timedelta(days=w.between(0, 60))
        bought = max(bought, birth + timedelta(days=200))
        if bought > day:
            bought = day
        for party, pct in split:
            db.ins("horse_registry.horse_ownership", dict(horse_id=hid, owner_party_id=party, ownership_pct=pct, effective_from=bought))
        # documents: equine passport (+ vaccination certificate)
        self.document(hid, name, reg, "PASSPORT", day, None)
        if w.chance(0.8):
            self.document(hid, name, reg, "VACCINATION_CERT", day, day + timedelta(days=w.between(120, 360)))
        if w.chance(0.25):
            self.document(hid, name, reg, "OWNERSHIP_DEED", day, None)
        # activation: ownership is 100 % today -> ACTIVE + registration fee to the main owner
        db.upd("horse_registry.horse", hid, dict(status="ACTIVE"))
        fee = w.fee("HORSE", "REGISTRATION_FEE")
        main = sorted(split, key=lambda o: (-o[1], o[0]))[0][0]
        if fee:
            db.publish("HORSE", "HORSE_REGISTRATION_FEE", "HREG-" + reg, day, fee, main, "Registration fee %s (%s)" % (name, reg))
        w.count("horses registered")
        h = Horse(hid, name, reg, sex, birth, ability=w.rnd.gauss(60, 9) + (4 if age in (4, 5) else 0), owners=split,
                  status="ACTIVE", active_from=day)
        if stud:
            db.upd("horse_registry.horse", hid, dict(status="RETIRED"))
            (w.sires if sex == "HORSE" else w.dams).append(hid)
            return hid
        # trainer
        trainer = w.pick(w.trainers)
        start = max(bought, day - timedelta(days=w.between(0, 300)))
        aid = db.ins("racing_participants.horse_trainer_assignment", dict(horse_id=hid, trainer_party_id=trainer, start_date=start))
        self.assign_ids[hid] = aid
        h.trainer = trainer
        # vaccination record
        self.medical(hid, day, "VACCINATION", "Equine influenza and tetanus booster.", None)
        w.horses[hid] = h
        return hid

    def document(self, hid, name, reg, kind, day, expires):
        w, db = self.w, self.db
        file_name = {"PASSPORT": "passport.pdf", "VACCINATION_CERT": "vaccination-certificate.pdf",
                     "OWNERSHIP_DEED": "ownership-deed.pdf", "IMPORT_PERMIT": "import-permit.pdf", "DNA_CERT": "dna-certificate.pdf"}[kind]
        token = "%032x" % w.rnd.getrandbits(128)
        rel = "horse/%d/%s__%s" % (hid, token, file_name)
        body = tiny_pdf("%s - %s" % (kind.replace("_", " ").title(), name),
                        ["Registration %s" % reg, "Rollingstone Turf Club - horse registry", "Issued %s" % day.isoformat(),
                         "Expires %s" % (expires.isoformat() if expires else "-")])
        sha = hashlib.sha256(body).hexdigest()
        if w.storage_root:
            path = os.path.join(w.storage_root, rel)
            os.makedirs(os.path.dirname(path), exist_ok=True)
            with open(path, "wb") as f:
                f.write(body)
        verified = None
        if w.chance(0.85):
            verified = datetime.combine(day + timedelta(days=w.between(1, 6)), datetime.min.time()) + timedelta(hours=w.between(14, 22))
            if verified.date() >= w.win.today:
                verified = None
        db.ins("horse_registry.horse_document", dict(horse_id=hid, document_type=kind, storage_uri=rel, sha256=sha,
                                                     verified_at=verified, expires_on=expires))
        w.count("horse documents")

    def medical(self, hid, day, kind, notes, withdrawal_until):
        self.db.ins("horse_registry.horse_medical_record", dict(horse_id=hid, veterinarian_party_id=self.w.pick(self.vets), recorded_on=day,
                                                                record_type=kind, notes=notes, withdrawal_until=withdrawal_until))
        self.w.count("medical records")

    # ------------------------------------------------------------------ daily
    def daily(self, d):
        w, db = self.w, self.db
        n = self.plan.get(d, 0)
        for i in range(n):
            db.at(at(d, 9, 15) + timedelta(minutes=7 * i), REGISTRAR)
            self.register(d, juvenile=(d.month <= 4 and w.chance(0.8)))
        if d.weekday() >= 5:
            return
        live = [h for h in w.horses.values() if h.status == "ACTIVE"]
        # semi-annual vaccination boosters
        for h in live:
            if (d - h.active_from).days > 0 and (d - h.active_from).days % 182 == 0:
                db.at(at(d, 8, 0) + timedelta(minutes=w.between(0, 300)), REGISTRAR)
                self.medical(h.id, d, "VACCINATION", "Six-monthly influenza booster.", None)
        # injuries and treatments (withdrawal from racing)
        if w.chance(0.10) and live:
            h = w.pick(live)
            weeks = w.between(2, 9)
            until = datetime.combine(d + timedelta(weeks=weeks), datetime.min.time())
            db.at(at(d, 10, 30), REGISTRAR)
            self.medical(h.id, d, "INJURY", w.pick(["Lameness, near fore - rest and box walking.", "Tendon strain - scan in 4 weeks.",
                                                     "Bruised foot - poultice and rest.", "Shin soreness - light work only.",
                                                     "Cut to off hind - stitched, antibiotics."]), until)
            h.withdrawn_until = max(h.withdrawn_until or d, until.date())
        if w.chance(0.12) and live:
            h = w.pick(live)
            db.at(at(d, 11, 0), REGISTRAR)
            days_ = w.between(2, 6)
            self.medical(h.id, d, "TREATMENT", "Anti-inflammatory course, %d days - withdrawal applies." % days_,
                         datetime.combine(d + timedelta(days=days_ + 2), datetime.min.time()))
            h.withdrawn_until = max(h.withdrawn_until or d, d + timedelta(days=days_ + 2))
        # private sales: the whole horse changes hands
        if w.chance(0.05) and live:
            self.sell(w.pick(live), d)
        # stable moves
        if w.chance(0.07) and live:
            self.move_stable(w.pick(live), d)
        # retirements
        if w.chance(0.035):
            old = [h for h in live if d.year - h.birth.year >= 7]
            if old:
                h = w.pick(old)
                db.at(at(d, 15, 0), REGISTRAR)
                db.upd("horse_registry.horse", h.id, dict(status="RETIRED"))
                h.status = "RETIRED"
                w.count("horses retired")

    def sell(self, h, d):
        w, db = self.w, self.db
        db.at(at(d, 14, 20), REGISTRAR)
        rows = db.q("SELECT id FROM horse_registry.horse_ownership WHERE horse_id = %s AND effective_to IS NULL AND effective_from < %s",
                    (h.id, d))
        if len(rows) != len(h.owners):
            return
        for (oid,) in rows:
            db.upd("horse_registry.horse_ownership", oid, dict(effective_to=d - timedelta(days=1)))
        buyer = w.pick([o for o in w.owners if o not in [x[0] for x in h.owners]])
        db.ins("horse_registry.horse_ownership", dict(horse_id=h.id, owner_party_id=buyer, ownership_pct=Decimal("100"), effective_from=d))
        h.owners = [(buyer, Decimal("100"))]
        w.count("horse sales")

    def move_stable(self, h, d):
        w, db = self.w, self.db
        aid = self.assign_ids.get(h.id)
        if aid is None:
            return
        start = db.one("SELECT start_date FROM racing_participants.horse_trainer_assignment WHERE id = %s", (aid,))
        if start >= d:
            return
        db.at(at(d, 9, 50), REGISTRAR)
        db.upd("racing_participants.horse_trainer_assignment", aid, dict(end_date=d - timedelta(days=1)))
        trainer = w.pick([t for t in w.trainers if t != h.trainer])
        self.assign_ids[h.id] = db.ins("racing_participants.horse_trainer_assignment",
                                       dict(horse_id=h.id, trainer_party_id=trainer, start_date=d))
        h.trainer = trainer
        w.count("stable moves")
