"""TurfBot's tools: read-only calls to the ERP services' /api/v1 endpoints.

Every tool belongs to one ERP module. A user is offered a tool only when their Keycloak roles would let them open
that module in the UI (<MODULE>_VIEW or <MODULE>_MANAGE; TC_ADMIN / TC_AUDITOR see every module), and the audit
tools only for TC_AUDITOR / TC_ADMIN - the same rule as core-service's audit pages. The tools node checks again
before running anything, so a tool the model was not given is refused (logged as DENIED) rather than executed.

The services are called as svc-chatbot (SVC_READ), so the role filter here is what keeps the answer inside the
user's own access.
"""
from __future__ import annotations

import re
from dataclasses import dataclass, field
from datetime import date, timedelta
from decimal import Decimal
from typing import Any, Callable

from ..integration.api import ApiError


class ToolInputError(ValueError):
    """Bad arguments from the model - sent back to it so it can correct itself."""


@dataclass
class ToolContext:
    api: Any
    cfg: Any
    user: Any
    today: date
    request_id: str | None = None

    def get(self, module: str, path: str, **params) -> Any:
        return self.api.get(module, path, params, self.request_id)


@dataclass(frozen=True)
class ToolSpec:
    name: str
    module: str
    description: str
    fn: Callable[..., Any]
    properties: dict[str, Any] = field(default_factory=dict)
    required: tuple[str, ...] = ()
    roles: tuple[str, ...] | None = None  # None = the module's VIEW / MANAGE role

    def allowed(self, roles: frozenset[str] | set[str]) -> bool:
        if self.roles is not None:
            return any(r in roles for r in self.roles)
        return bool({f"{self.module}_VIEW", f"{self.module}_MANAGE", "TC_ADMIN", "TC_AUDITOR"} & set(roles))

    def anthropic_schema(self) -> dict[str, Any]:
        """The Messages API tool format: name, description, input_schema (JSON Schema)."""
        return {"name": self.name, "description": self.description,
                "input_schema": {"type": "object", "properties": self.properties, "required": list(self.required)}}


REGISTRY: dict[str, ToolSpec] = {}
AUDIT_ROLES = ("TC_AUDITOR", "TC_ADMIN")


def tool(name: str, module: str, description: str, properties: dict | None = None, required: tuple[str, ...] = (),
         roles: tuple[str, ...] | None = None):
    def decorator(fn):
        if name in REGISTRY:
            raise RuntimeError(f"Duplicate tool {name}")
        REGISTRY[name] = ToolSpec(name, module, description.strip(), fn, properties or {}, required, roles)
        return fn
    return decorator


def tools_for(roles) -> list[ToolSpec]:
    return [t for t in REGISTRY.values() if t.allowed(roles)]


# ----------------------------------------------------------------------------- argument helpers

def _s(kind: str, desc: str, **extra) -> dict[str, Any]:
    return {"type": kind, "description": desc, **extra}


DATE = _s("string", "ISO date YYYY-MM-DD", format="date")
ID = _s("integer", "Numeric id")


def _date(value: Any, name: str) -> str | None:
    if value in (None, ""):
        return None
    try:
        return date.fromisoformat(str(value)[:10]).isoformat()
    except ValueError as e:
        raise ToolInputError(f"{name} must be an ISO date (YYYY-MM-DD), got {value!r}") from e


def _int(value: Any, name: str, required: bool = False) -> int | None:
    if value in (None, ""):
        if required:
            raise ToolInputError(f"{name} is required")
        return None
    try:
        return int(value)
    except (TypeError, ValueError) as e:
        raise ToolInputError(f"{name} must be a whole number, got {value!r}") from e


def _upper(value: Any) -> str | None:
    return str(value).strip().upper() if value not in (None, "") else None


def _norm(text: Any) -> str:
    return re.sub(r"[^a-z0-9]+", " ", str(text or "").lower()).strip()


def _matches(query: str | None, *fields: Any) -> bool:
    """Every word of the query appears somewhere in the fields (case and punctuation ignored)."""
    if not query:
        return True
    hay = " ".join(_norm(f) for f in fields if f is not None)
    return all(word in hay for word in _norm(query).split())


def _dec(value: Any) -> Decimal:
    return Decimal(str(value)) if value is not None else Decimal("0")


def _money(value: Decimal) -> float:
    return float(value.quantize(Decimal("0.01")))


def _content(page: Any) -> list:
    return page.get("content", []) if isinstance(page, dict) else (page or [])


# ============================================================================= CORE

@tool("list_legal_entities", "CORE", "List the club's legal entities (id, code, name, base currency).")
def list_legal_entities(ctx: ToolContext):
    return ctx.get("CORE", "/legal-entities")


@tool("list_venues", "CORE", "List the club's venues (racecourses and sites) with their legal entity and time zone.")
def list_venues(ctx: ToolContext):
    return ctx.get("CORE", "/venues")


@tool("search_parties", "CORE",
      "Search the shared party register (people and organisations: owners, trainers, jockeys, suppliers, members, "
      "customers) by name, external reference or email. Returns ids, contact details and addresses.",
      {"query": _s("string", "Name, external reference (e.g. OWN-0001) or email fragment"),
       "party_type": _s("string", "Optional filter", enum=["PERSON", "ORGANIZATION"])}, ("query",))
def search_parties(ctx: ToolContext, query: str, party_type: str | None = None):
    return _content(ctx.get("CORE", "/parties", q=query, type=_upper(party_type), size=25))


@tool("get_party", "CORE", "Full details of one party by id, including all addresses.", {"party_id": ID}, ("party_id",))
def get_party(ctx: ToolContext, party_id: int):
    return ctx.get("CORE", f"/parties/{_int(party_id, 'party_id', True)}")


@tool("club_calendar", "CORE", "Open / closed days of a venue for one month (with notes).",
      {"venue_id": ID, "month": _s("string", "YYYY-MM; defaults to the current month")}, ("venue_id",))
def club_calendar(ctx: ToolContext, venue_id: int, month: str | None = None):
    if month and not re.fullmatch(r"\d{4}-\d{2}", month):
        raise ToolInputError("month must look like 2026-11")
    return ctx.get("CORE", "/calendar", venueId=_int(venue_id, "venue_id", True), month=month)


@tool("reference_values", "CORE", "The allowed values of a reference-data domain, e.g. COUNTRY, CURRENCY, TAX_CODE, "
      "HORSE_BREED, UOM, ITEM_CATEGORY_CLASS, RACE_OFFICIAL_ROLE.",
      {"domain": _s("string", "Reference domain code")}, ("domain",))
def reference_values(ctx: ToolContext, domain: str):
    return ctx.get("CORE", f"/reference-data/{_upper(domain)}")


@tool("party_change_history", "CORE",
      "Audit trail of a party: who changed its details or any of its addresses, when, and the before / after value "
      "of every changed field. Use for questions like 'who changed X's address last week'. Accepts a party name "
      "or id; when several parties match the name, the candidates are returned so you can ask which one.",
      {"party": _s("string", "Party name, external reference or numeric id"),
       "from_date": DATE, "to_date": DATE}, ("party",), roles=AUDIT_ROLES)
def party_change_history(ctx: ToolContext, party: str, from_date: str | None = None, to_date: str | None = None):
    target = _resolve_party(ctx, party)
    if "candidates" in target or not target.get("found", True):
        return target
    changes = ctx.get("CORE", f"/parties/{target['id']}/audit", **{"from": _date(from_date, "from_date"),
                                                                    "to": _date(to_date, "to_date")})
    return {"party": {"id": target["id"], "name": target["displayName"], "externalRef": target.get("externalRef")},
            "from": from_date, "to": to_date, "changes": changes}


@tool("audit_events", "CORE",
      "Search the ERP-wide audit trail (every insert / update / delete on audited tables), newest first. Filter by "
      "database schema (e.g. enterprise_core, financial_ap, horse_registry), table, record id, actor (Keycloak "
      "username) and date range.",
      {"schema": _s("string", "Database schema"), "table": _s("string", "Table name"), "record_id": ID,
       "actor": _s("string", "Username that made the change"), "from_date": DATE, "to_date": DATE,
       "limit": _s("integer", "Max rows (1-200, default 50)")}, roles=AUDIT_ROLES)
def audit_events(ctx: ToolContext, schema=None, table=None, record_id=None, actor=None, from_date=None, to_date=None,
                 limit=None):
    size = max(1, min(_int(limit, "limit") or 50, 200))
    return ctx.get("CORE", "/audit-events", schema=schema, table=table, recordId=_int(record_id, "record_id"),
                   actor=actor, size=size, **{"from": _date(from_date, "from_date"), "to": _date(to_date, "to_date")})


def _resolve_party(ctx: ToolContext, party: Any) -> dict[str, Any]:
    text = str(party or "").strip()
    if not text:
        raise ToolInputError("party is required")
    if text.isdigit():
        p = ctx.get("CORE", f"/parties/{int(text)}")
        return {**p, "found": True}
    hits = _content(ctx.get("CORE", "/parties", q=text, size=10))
    if not hits:
        # the API matches the whole phrase; retry with the longest word ("Blue Ridge's" -> "Ridge")
        words = sorted(_norm(text).split(), key=len, reverse=True)
        if words and words[0] != _norm(text):
            hits = [h for h in _content(ctx.get("CORE", "/parties", q=words[0], size=25))
                    if _matches(text, h.get("displayName"), h.get("externalRef"))]
    if not hits:
        return {"found": False, "message": f"No party matches '{text}'."}
    exact = [h for h in hits if _norm(h.get("displayName")) == _norm(text) or _norm(h.get("externalRef")) == _norm(text)]
    if len(exact) == 1:
        return {**exact[0], "found": True}
    if len(hits) == 1:
        return {**hits[0], "found": True}
    return {"found": False, "candidates": [{"id": h["id"], "name": h["displayName"], "type": h.get("type"),
                                            "externalRef": h.get("externalRef")} for h in hits],
            "message": "Several parties match - ask the user which one they mean."}


# ============================================================================= GL

def _entity_id(ctx: ToolContext, entity: Any) -> int:
    if entity not in (None, "") and str(entity).isdigit():
        return int(entity)
    entities = ctx.get("CORE", "/legal-entities")
    if entity not in (None, ""):
        for e in entities:
            if _norm(e.get("code")) == _norm(entity) or _matches(str(entity), e.get("name")):
                return e["id"]
        raise ToolInputError(f"No legal entity matches {entity!r}; known: " + ", ".join(e["code"] for e in entities))
    active = [e for e in entities if e.get("active", True)] or entities
    if not active:
        raise ToolInputError("No legal entities are set up")
    return active[0]["id"]


ENTITY = _s("string", "Legal entity code or id; defaults to the main entity")


@tool("gl_accounts", "GL", "Chart of accounts of a legal entity (code, name, type, posting flag). Optional text filter.",
      {"entity": ENTITY, "query": _s("string", "Filter on account code or name")})
def gl_accounts(ctx: ToolContext, entity=None, query=None):
    rows = ctx.get("GL", "/accounts", entityId=_entity_id(ctx, entity))
    return [a for a in rows if _matches(query, *a.values())] if query else rows


@tool("trial_balance", "GL", "Trial balance (debits, credits and balance per account) for a date range from posted journals.",
      {"entity": ENTITY, "from_date": DATE, "to_date": DATE,
       "currency": _s("string", "Currency, default USD")})
def trial_balance(ctx: ToolContext, entity=None, from_date=None, to_date=None, currency=None):
    return ctx.get("GL", "/trial-balance", entityId=_entity_id(ctx, entity), currency=_upper(currency) or "USD",
                   **{"from": _date(from_date, "from_date"), "to": _date(to_date, "to_date")})


@tool("get_journal", "GL", "One GL journal with its lines, by journal id.", {"journal_id": ID}, ("journal_id",))
def get_journal(ctx: ToolContext, journal_id):
    return ctx.get("GL", f"/journals/{_int(journal_id, 'journal_id', True)}")


# ============================================================================= HORSE

@tool("search_horses", "HORSE", "Search registered horses by name or registration number.",
      {"query": _s("string", "Name or registration number fragment"),
       "status": _s("string", "Optional", enum=["PENDING", "ACTIVE", "RETIRED", "DECEASED", "SUSPENDED"])})
def search_horses(ctx: ToolContext, query=None, status=None):
    return _content(ctx.get("HORSE", "/horses", q=query, status=_upper(status), size=50))


@tool("get_horse", "HORSE", "Full horse record by id: pedigree, colour, breed, documents, medical summary, current owners.",
      {"horse_id": ID}, ("horse_id",))
def get_horse(ctx: ToolContext, horse_id):
    return ctx.get("HORSE", f"/horses/{_int(horse_id, 'horse_id', True)}")


@tool("horse_ownership", "HORSE", "Owners of a horse and their percentage shares on a date (default today).",
      {"horse_id": ID, "date": DATE}, ("horse_id",))
def horse_ownership(ctx: ToolContext, horse_id, date=None):
    return ctx.get("HORSE", f"/horses/{_int(horse_id, 'horse_id', True)}/ownership", date=_date(date, "date"))


@tool("horse_eligibility", "HORSE", "Whether a horse may race on a date, and the reasons if not.",
      {"horse_id": ID, "date": DATE}, ("horse_id",))
def horse_eligibility(ctx: ToolContext, horse_id, date=None):
    return ctx.get("HORSE", f"/horses/{_int(horse_id, 'horse_id', True)}/eligibility", date=_date(date, "date"))


# ============================================================================= PARTICIPANT

LICENCE_TYPE = _s("string", "Licence type", enum=["JOCKEY", "TRAINER", "OWNER", "OFFICIAL"])


@tool("list_licences", "PARTICIPANT", "Racing licences (jockey, trainer, owner, official) with holder, number, validity and status.",
      {"party_id": ID, "licence_type": LICENCE_TYPE, "status": _s("string", "ACTIVE, SUSPENDED, EXPIRED or REVOKED")})
def list_licences(ctx: ToolContext, party_id=None, licence_type=None, status=None):
    return ctx.get("PARTICIPANT", "/licences", partyId=_int(party_id, "party_id"), type=_upper(licence_type),
                   status=_upper(status), size=200)


@tool("check_licence", "PARTICIPANT", "Is a party's licence of a type valid on a date (default today)?",
      {"party_id": ID, "licence_type": LICENCE_TYPE, "date": DATE}, ("party_id", "licence_type"))
def check_licence(ctx: ToolContext, party_id, licence_type, date=None):
    return ctx.get("PARTICIPANT", "/licences/check", partyId=_int(party_id, "party_id", True), type=_upper(licence_type),
                   date=_date(date, "date"))


@tool("horse_trainer", "PARTICIPANT", "The trainer assigned to a horse on a date (default today).",
      {"horse_id": ID, "date": DATE}, ("horse_id",))
def horse_trainer(ctx: ToolContext, horse_id, date=None):
    return ctx.get("PARTICIPANT", f"/horses/{_int(horse_id, 'horse_id', True)}/trainer", date=_date(date, "date"))


@tool("participant_profile", "PARTICIPANT", "Racing profile of a party: licences, jockey contracts, horses in training.",
      {"party_id": ID}, ("party_id",))
def participant_profile(ctx: ToolContext, party_id):
    return ctx.get("PARTICIPANT", f"/participants/{_int(party_id, 'party_id', True)}")


# ============================================================================= RACING

@tool("find_meetings", "RACING", "Race meetings between two dates (inclusive) with venue and status.",
      {"from_date": DATE, "to_date": DATE})
def find_meetings(ctx: ToolContext, from_date=None, to_date=None):
    return ctx.get("RACING", "/meetings", **{"from": _date(from_date, "from_date"), "to": _date(to_date, "to_date")})


@tool("race_card", "RACING",
      "The race card: every race of a meeting with start time, distance, surface, purse, runners (saddlecloth, draw, "
      "horse, jockey, trainer, weight) and officials. Give the meeting date (resolve words like 'Saturday' to a date "
      "first) or a meeting id; with neither, the next meeting from today is used.",
      {"meeting_date": DATE, "meeting_id": ID})
def race_card(ctx: ToolContext, meeting_date=None, meeting_id=None):
    mid = _int(meeting_id, "meeting_id")
    if mid:
        return [ctx.get("RACING", f"/meetings/{mid}/race-card")]
    day = _date(meeting_date, "meeting_date")
    if day:
        meetings = ctx.get("RACING", "/meetings", **{"from": day, "to": day})
        if not meetings:
            later = ctx.get("RACING", "/meetings", **{"from": day, "to": (date.fromisoformat(day) + timedelta(days=60)).isoformat()})
            return {"found": False, "message": f"No race meeting is scheduled on {day}.", "nextMeetings": later[:3]}
    else:
        horizon = (ctx.today + timedelta(days=90)).isoformat()
        meetings = ctx.get("RACING", "/meetings", **{"from": ctx.today.isoformat(), "to": horizon})
        if not meetings:
            return {"found": False, "message": "No race meeting is scheduled in the next 90 days."}
        meetings = [m for m in meetings if m["meetingDate"] == meetings[0]["meetingDate"]]
    return [ctx.get("RACING", f"/meetings/{m['id']}/race-card") for m in meetings]


@tool("get_race", "RACING", "One race by id: details, runners, officials and results if run.", {"race_id": ID}, ("race_id",))
def get_race(ctx: ToolContext, race_id):
    return ctx.get("RACING", f"/races/{_int(race_id, 'race_id', True)}")


@tool("race_results", "RACING", "Finishing order of a race, finish times, disqualifications and whether the result is official.",
      {"race_id": ID}, ("race_id",))
def race_results(ctx: ToolContext, race_id):
    return ctx.get("RACING", f"/races/{_int(race_id, 'race_id', True)}/results")


# ============================================================================= WAGERING

@tool("race_pools", "WAGERING", "Tote pools of a race: bet type, takeout, total staked, status and declared dividends.",
      {"race_id": ID}, ("race_id",))
def race_pools(ctx: ToolContext, race_id):
    return ctx.get("WAGERING", f"/races/{_int(race_id, 'race_id', True)}/pools")


@tool("winning_tickets", "WAGERING", "Winning tickets of a race with dividend and paid status.", {"race_id": ID}, ("race_id",))
def winning_tickets(ctx: ToolContext, race_id):
    return ctx.get("WAGERING", f"/races/{_int(race_id, 'race_id', True)}/winning-tickets")


@tool("get_ticket", "WAGERING", "One wagering ticket by id: selections, stake, channel, status.", {"ticket_id": ID}, ("ticket_id",))
def get_ticket(ctx: ToolContext, ticket_id):
    return ctx.get("WAGERING", f"/tickets/{_int(ticket_id, 'ticket_id', True)}")


# ============================================================================= PRIZE

@tool("prize_schedule", "PRIZE", "Prize money split by finishing position for a race.", {"race_id": ID}, ("race_id",))
def prize_schedule(ctx: ToolContext, race_id):
    return ctx.get("PRIZE", f"/races/{_int(race_id, 'race_id', True)}/prize-schedule")


@tool("race_awards", "PRIZE", "Prize awards of a race: horse, payee (owner / trainer / jockey), amount, status.",
      {"race_id": ID}, ("race_id",))
def race_awards(ctx: ToolContext, race_id):
    return ctx.get("PRIZE", f"/races/{_int(race_id, 'race_id', True)}/awards")


@tool("party_awards", "PRIZE", "All prize awards paid or payable to a party (owner, trainer or jockey).",
      {"party_id": ID}, ("party_id",))
def party_awards(ctx: ToolContext, party_id):
    return ctx.get("PRIZE", f"/parties/{_int(party_id, 'party_id', True)}/awards")


@tool("ticket_payout", "PRIZE", "Payout of a winning ticket: gross, tax withheld, net, status.", {"ticket_id": ID}, ("ticket_id",))
def ticket_payout(ctx: ToolContext, ticket_id):
    return ctx.get("PRIZE", f"/tickets/{_int(ticket_id, 'ticket_id', True)}/payout")


# ============================================================================= MEMBERSHIP

@tool("membership_plans", "MEMBERSHIP", "Membership plans with annual fee and guest allowance.")
def membership_plans(ctx: ToolContext):
    return ctx.get("MEMBERSHIP", "/plans")


@tool("search_members", "MEMBERSHIP", "Search club members by name, member number or email.",
      {"query": _s("string", "Name, member number or email fragment"),
       "status": _s("string", "APPLIED, ACTIVE, SUSPENDED, EXPIRED or CANCELLED")})
def search_members(ctx: ToolContext, query=None, status=None):
    return ctx.get("MEMBERSHIP", "/members", q=query, status=_upper(status))


@tool("member_details", "MEMBERSHIP", "One member with dependents and renewal history.", {"member_id": ID}, ("member_id",))
def member_details(ctx: ToolContext, member_id):
    return ctx.get("MEMBERSHIP", f"/members/{_int(member_id, 'member_id', True)}")


@tool("member_standing", "MEMBERSHIP", "Whether a member (by member id, or a member's or dependent's party id) is in good "
      "standing, with the reasons if not.", {"member_id": ID, "party_id": ID})
def member_standing(ctx: ToolContext, member_id=None, party_id=None):
    if member_id in (None, "") and party_id in (None, ""):
        raise ToolInputError("Give member_id or party_id")
    return ctx.get("MEMBERSHIP", "/members/standing", memberId=_int(member_id, "member_id"), partyId=_int(party_id, "party_id"))


# ============================================================================= HOSPITALITY

@tool("hospitality_outlets", "HOSPITALITY", "Restaurants, bars and function rooms with capacity.")
def hospitality_outlets(ctx: ToolContext):
    return ctx.get("HOSPITALITY", "/outlets")


@tool("outlet_menu", "HOSPITALITY", "Menu of an outlet with prices and tax codes.", {"outlet_id": ID}, ("outlet_id",))
def outlet_menu(ctx: ToolContext, outlet_id):
    return ctx.get("HOSPITALITY", f"/outlets/{_int(outlet_id, 'outlet_id', True)}/menu")


@tool("table_reservations", "HOSPITALITY", "Table reservations on a day (default today).", {"date": DATE})
def table_reservations(ctx: ToolContext, date=None):
    return ctx.get("HOSPITALITY", "/reservations", date=_date(date, "date"))


@tool("club_events", "HOSPITALITY", "Upcoming club events with capacity, places booked, places left and price.",
      {"query": _s("string", "Optional filter on title or code")})
def club_events(ctx: ToolContext, query=None):
    rows = ctx.get("HOSPITALITY", "/events")
    return [e for e in rows if _matches(query, e.get("title"), e.get("code"), e.get("outlet"))]


# ============================================================================= INVENTORY

@tool("find_items", "INVENTORY", "Stock items (SKU, description, category, unit, standard cost, reorder point). Optional text filter.",
      {"query": _s("string", "Filter on SKU, description or category"),
       "include_inactive": _s("boolean", "Include inactive items (default false)")})
def find_items(ctx: ToolContext, query=None, include_inactive=False):
    rows = ctx.get("INVENTORY", "/items")
    return [i for i in rows if (include_inactive or i.get("active", True))
            and _matches(query, i.get("sku"), i.get("description"), i.get("category"))]


@tool("stock_locations", "INVENTORY", "Stores and stock locations by venue.")
def stock_locations(ctx: ToolContext):
    return ctx.get("INVENTORY", "/locations")


@tool("stock_on_hand", "INVENTORY", "Quantity and value on hand by item and location. Filter by item text and / or location code.",
      {"item": _s("string", "SKU or description fragment"), "location": _s("string", "Location code or name")})
def stock_on_hand(ctx: ToolContext, item=None, location=None):
    location_id = None
    if location:
        locs = [l for l in ctx.get("INVENTORY", "/locations") if _norm(l["code"]) == _norm(location)
                or _matches(location, l.get("code"), l.get("name"))]
        if not locs:
            return {"found": False, "message": f"No stock location matches '{location}'."}
        if len(locs) == 1:
            location_id = locs[0]["id"]
    rows = ctx.get("INVENTORY", "/stock", locationId=location_id)
    if location and location_id is None:
        rows = [r for r in rows if _matches(location, r.get("locationCode"))]
    return [r for r in rows if _matches(item, r.get("sku"), r.get("description"), r.get("category"))]


@tool("items_below_reorder", "INVENTORY", "Items at or below their reorder point (stock across all locations) with the "
      "suggested order quantity.")
def items_below_reorder(ctx: ToolContext):
    return ctx.get("INVENTORY", "/stock/below-reorder")


# ============================================================================= PROCUREMENT

@tool("list_suppliers", "PROCUREMENT", "Suppliers with code, payment terms, tax id and status. Optional text filter.",
      {"query": _s("string", "Filter on supplier code or name")})
def list_suppliers(ctx: ToolContext, query=None):
    return [s for s in ctx.get("PROCUREMENT", "/suppliers") if _matches(query, s.get("code"), s.get("name"))]


@tool("purchase_orders", "PROCUREMENT", "Purchase orders (newest first) with supplier, total, status and lines.",
      {"status": _s("string", "DRAFT, APPROVED, SENT, PART_RECEIVED, RECEIVED or CANCELLED"),
       "supplier": _s("string", "Supplier code or name fragment")})
def purchase_orders(ctx: ToolContext, status=None, supplier=None):
    rows = ctx.get("PROCUREMENT", "/purchase-orders", status=_upper(status))
    return [o for o in rows if _matches(supplier, o.get("supplierCode"), o.get("supplierName"))]


@tool("get_purchase_order", "PROCUREMENT", "One purchase order with its lines, by id.", {"po_id": ID}, ("po_id",))
def get_purchase_order(ctx: ToolContext, po_id):
    return ctx.get("PROCUREMENT", f"/purchase-orders/{_int(po_id, 'po_id', True)}")


@tool("get_goods_receipt", "PROCUREMENT", "One goods receipt with accepted / rejected quantities, by id.",
      {"receipt_id": ID}, ("receipt_id",))
def get_goods_receipt(ctx: ToolContext, receipt_id):
    return ctx.get("PROCUREMENT", f"/goods-receipts/{_int(receipt_id, 'receipt_id', True)}")


# ============================================================================= AP

AP_OPEN = ("APPROVED", "POSTED", "PART_PAID")


def _ap_row(i: dict, today: date) -> dict:
    due = i.get("dueDate")
    overdue = (today - date.fromisoformat(due)).days if due else None
    return {"id": i["id"], "reference": i.get("reference"), "invoiceNumber": i.get("invoiceNumber"),
            "supplierCode": i.get("supplierCode"), "supplierName": i.get("supplierName"), "poNumber": i.get("poNumber"),
            "invoiceDate": i.get("invoiceDate"), "dueDate": due, "daysOverdue": overdue if overdue and overdue > 0 else 0,
            "currency": i.get("currency"), "grossAmount": i.get("grossAmount"), "balance": i.get("balance"),
            "status": i.get("status")}


@tool("ap_invoices", "AP", "Supplier invoices (newest first, up to 200) with balance and status. Filter by status and supplier text.",
      {"status": _s("string", "DRAFT, APPROVED, POSTED, PART_PAID, PAID or VOID"),
       "supplier": _s("string", "Supplier code or name fragment")})
def ap_invoices(ctx: ToolContext, status=None, supplier=None):
    rows = ctx.get("AP", "/invoices", status=_upper(status))
    return [_ap_row(i, ctx.today) for i in rows if _matches(supplier, i.get("supplierCode"), i.get("supplierName"))]


@tool("outstanding_payables", "AP",
      "What the club owes suppliers: open (approved, posted or part-paid) supplier invoices with a balance, totals by "
      "currency and days overdue, optionally for one supplier. Draft invoices not yet approved are listed separately.",
      {"supplier": _s("string", "Supplier code or name fragment, e.g. 'Prairie Feed'")})
def outstanding_payables(ctx: ToolContext, supplier=None):
    rows = [i for i in ctx.get("AP", "/invoices") if _matches(supplier, i.get("supplierCode"), i.get("supplierName"))]
    open_rows = [_ap_row(i, ctx.today) for i in rows if i.get("status") in AP_OPEN and _dec(i.get("balance")) > 0]
    drafts = [_ap_row(i, ctx.today) for i in rows if i.get("status") == "DRAFT"]
    totals: dict[str, Decimal] = {}
    overdue: dict[str, Decimal] = {}
    for r in open_rows:
        totals[r["currency"]] = totals.get(r["currency"], Decimal("0")) + _dec(r["balance"])
        if r["daysOverdue"]:
            overdue[r["currency"]] = overdue.get(r["currency"], Decimal("0")) + _dec(r["balance"])
    return {"supplierFilter": supplier, "asOf": ctx.today.isoformat(),
            "suppliersMatched": sorted({f"{i.get('supplierCode')} {i.get('supplierName')}" for i in rows}),
            "openInvoices": sorted(open_rows, key=lambda r: r["dueDate"] or ""),
            "totalOutstanding": {k: _money(v) for k, v in totals.items()},
            "totalOverdue": {k: _money(v) for k, v in overdue.items()},
            "draftsNotYetApproved": drafts}


@tool("get_ap_invoice", "AP", "One supplier invoice with lines and payments, by id.", {"invoice_id": ID}, ("invoice_id",))
def get_ap_invoice(ctx: ToolContext, invoice_id):
    return ctx.get("AP", f"/invoices/{_int(invoice_id, 'invoice_id', True)}")


@tool("ap_ageing", "AP", "Accounts payable ageing buckets on a date, reconciled to GL account 2100.", {"as_of": DATE})
def ap_ageing(ctx: ToolContext, as_of=None):
    return ctx.get("AP", "/ageing", asOf=_date(as_of, "as_of"))


# ============================================================================= AR

@tool("ar_invoices", "AR", "Customer invoices (stabling, fees, member charges...) with balance and status. Filter by status, "
      "customer text and source module (e.g. MEMBERSHIP, HOSPITALITY, RACING).",
      {"status": _s("string", "DRAFT, POSTED, PART_PAID, PAID or VOID"), "customer": _s("string", "Customer name fragment"),
       "source_module": _s("string", "Module that raised the charge")})
def ar_invoices(ctx: ToolContext, status=None, customer=None, source_module=None):
    rows = ctx.get("AR", "/invoices", status=_upper(status), sourceModule=_upper(source_module))
    return [{k: v for k, v in i.items() if k not in ("lines", "receipts")} for i in rows if _matches(customer, i.get("customer"))]


@tool("customer_balance", "AR", "What a customer owes the club: open invoices and total, by customer name or party id.",
      {"customer": _s("string", "Customer name or party id")}, ("customer",))
def customer_balance(ctx: ToolContext, customer):
    text = str(customer).strip()
    if text.isdigit():
        return ctx.get("AR", f"/customers/{int(text)}/balance")
    found: dict[int, str] = {}
    for i in ctx.get("AR", "/invoices"):
        if _matches(text, i.get("customer")):
            found[i["customerPartyId"]] = i.get("customer")
    if not found:
        return {"found": False, "message": f"No receivables invoices exist for a customer matching '{text}'."}
    if len(found) > 1:
        return {"found": False, "candidates": [{"partyId": k, "customer": v} for k, v in found.items()],
                "message": "Several customers match - ask the user which one."}
    party_id, name = next(iter(found.items()))
    return {"customer": name, **ctx.get("AR", f"/customers/{party_id}/balance")}


@tool("get_ar_invoice", "AR", "One customer invoice with lines and receipts, by id.", {"invoice_id": ID}, ("invoice_id",))
def get_ar_invoice(ctx: ToolContext, invoice_id):
    return ctx.get("AR", f"/invoices/{_int(invoice_id, 'invoice_id', True)}")


@tool("ar_ageing", "AR", "Accounts receivable ageing buckets on a date, reconciled to GL accounts 1200 / 1210.", {"as_of": DATE})
def ar_ageing(ctx: ToolContext, as_of=None):
    return ctx.get("AR", "/ageing", asOf=_date(as_of, "as_of"))


# ============================================================================= TREASURY

@tool("cash_position", "TREASURY", "Book balance of every bank account, last statement date and closing balance, unmatched lines.")
def cash_position(ctx: ToolContext):
    return ctx.get("TREASURY", "/cash-position")


@tool("bank_transactions", "TREASURY", "Imported bank statement lines of a bank account (use cash_position for account ids).",
      {"bank_account_id": ID, "status": _s("string", "IMPORTED, MATCHED or RECONCILED")}, ("bank_account_id",))
def bank_transactions(ctx: ToolContext, bank_account_id, status=None):
    return ctx.get("TREASURY", f"/bank-accounts/{_int(bank_account_id, 'bank_account_id', True)}/transactions",
                   status=_upper(status))


__all__ = ["REGISTRY", "ToolContext", "ToolInputError", "ToolSpec", "tools_for", "ApiError", "AUDIT_ROLES"]
