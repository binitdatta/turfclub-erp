"""Shared state of the simulated club: who exists, what they own, which accounts and fees apply."""
import random
from dataclasses import dataclass, field
from datetime import date, timedelta
from decimal import Decimal

from .clock import Window
from .names import NamePool

# realistic users (Keycloak realm turfclub) - each action runs as the user whose role does it in the services
TCADMIN, COREADMIN, REGISTRAR, STEWARD, TOTE = "tcadmin", "coreadmin", "registrar", "steward", "tote"
MEMBERDESK, HOSPITALITY, STOREKEEPER, BUYER, ACCOUNTANT = "memberdesk", "hospitality", "storekeeper", "buyer", "accountant"
SYS_POOL_CLOSE = "system:pool-close"
SYS_LICENCE_EXPIRY = "system:licence-expiry"
SYS_MEMBER_EXPIRY = "system:membership-expiry"


@dataclass
class Party:
    id: int
    name: str
    kind: str  # PERSON / ORGANIZATION
    email: str = None


@dataclass
class Horse:
    id: int
    name: str
    reg_no: str
    sex: str
    birth: date
    ability: float
    owners: list = field(default_factory=list)          # [(party_id, pct)] currently in force
    trainer: int = None
    last_run: date = None
    withdrawn_until: date = None
    runs: int = 0
    status: str = "ACTIVE"
    active_from: date = None


@dataclass
class Licence:
    id: int
    party_id: int
    kind: str
    valid_from: date
    valid_to: date
    status: str = "ACTIVE"


@dataclass
class Member:
    id: int
    party_id: int
    plan: str
    number: str
    joined: date
    expires: date = None
    status: str = "APPLIED"
    open_renewal: int = None


class World:
    def __init__(self, db, today, seed=20261114, scale=1.0, storage_root=None):
        self.db = db
        self.rnd = random.Random(seed)
        self.win = Window(today)
        self.names = NamePool(self.rnd)
        self.scale = scale
        self.storage_root = storage_root
        self.parties = {}        # id -> Party
        self.horses = {}         # id -> Horse
        self.sires, self.dams = [], []
        self.jockeys, self.trainers, self.owners, self.officials, self.stewards = [], [], [], [], []
        self.licences = []       # Licence
        self.members = {}        # id -> Member
        self.employees = []      # (party_id, monthly salary)
        self.accounts = {}       # code -> id
        self.fees = {}
        self.suppliers = {}      # code -> (supplier_id, party_id, terms)
        self.items = {}          # sku -> dict
        self.locations = {}      # code -> id
        self.outlets = {}        # code -> id
        self.menu = {}           # outlet code -> [(id, sku, price, tax_code)]
        self.tables = {}         # outlet code -> [(id, seats)]
        self.stats = {}
        # cash on hand (1110) movements of the week, banked every Monday
        self.cash_week = Decimal(0)
        self.blue_ridge = 7
        self.evelyn = 11
        self.priya = 2
        self.vet = 8

    def count(self, key, n=1):
        self.stats[key] = self.stats.get(key, 0) + n

    # ------------------------------------------------------------------ lookups
    def load_reference(self):
        db = self.db
        for code, i in db.q("SELECT account_code, id FROM financial_gl.gl_account WHERE entity_id = 1"):
            self.accounts[code] = i
        for module, code, amount in db.q("SELECT module_code, fee_code, amount FROM reference_data.fee_schedule WHERE entity_id = 1 AND active"):
            self.fees[(module, code)] = Decimal(amount)
        for code, i in db.q("SELECT code, id FROM inventory.stock_location"):
            self.locations[code] = i
        for code, i in db.q("SELECT code, id FROM hospitality.outlet"):
            self.outlets[code] = i

    def fee(self, module, code, default=None):
        return self.fees.get((module, code), default)

    def licence_ok(self, party_id, kind, day):
        return any(l.party_id == party_id and l.kind == kind and l.status == "ACTIVE" and l.valid_from <= day <= l.valid_to
                   for l in self.licences)

    def main_owner(self, horse):
        """Largest share first (the services order owners by share desc)."""
        return sorted(horse.owners, key=lambda o: (-o[1], o[0]))[0][0]

    def chance(self, p):
        return self.rnd.random() < p

    def pick(self, seq):
        return self.rnd.choice(seq)

    def between(self, a, b):
        return self.rnd.randint(a, b)

    def is_open_day(self, d):
        return not (d.month == 12 and d.day == 25) and not (d.month == 1 and d.day == 1)

    def next_weekday(self, d, weekday):
        while d.weekday() != weekday:
            d += timedelta(days=1)
        return d
