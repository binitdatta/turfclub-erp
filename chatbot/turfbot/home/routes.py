"""The public landing page (/): what TurfBot is, the ERP modules it reads, the architecture, the technology and the
Python dependencies. No sign-in needed - it shows no ERP data, only how the system is built. The chat lives at /chat."""
from __future__ import annotations

import re
from pathlib import Path

from flask import Blueprint, current_app, render_template

from ..agent.tools import REGISTRY
from ..auth.session import current_user
from ..config import MODULES

bp = Blueprint("home", __name__)

REQUIREMENTS = Path(__file__).resolve().parent.parent.parent / "requirements.txt"

# module code -> (Spring Boot service, what it does for the club)
SERVICES = {
    "CORE": ("core-service", "Legal entities, venues, the shared party register (people and organisations), the business "
                             "calendar, reference data, fee schedule and the ERP-wide audit trail."),
    "GL": ("finance-gl-service", "Chart of accounts, fiscal periods, journals and the trial balance. Every other module "
                                 "posts here through accounting events and posting rules."),
    "HORSE": ("horse-registry-service", "Registered horses, pedigree, ownership shares, passports and certificates, vet "
                                        "records and medical withdrawals that decide eligibility to race."),
    "PARTICIPANT": ("racing-participants-service", "Jockey, trainer, owner and official licences, jockey contracts and "
                                                   "the trainer assigned to each horse."),
    "RACING": ("racing-operations-service", "Race meetings and cards, entries, scratchings, the barrier draw, officials, "
                                            "results and stewards' certification."),
    "WAGERING": ("wagering-service", "Tote pools per race, tickets by channel, pool closing, settlement, dividends, "
                                     "refunds, breakage and minus pools."),
    "PRIZE": ("prizes-settlement-service", "Prize schedules, prize money to owners, trainers and jockeys, winning-ticket "
                                           "payouts and tax withholding."),
    "MEMBERSHIP": ("membership-service", "Members, plans, dependents, renewals, receipts and good standing."),
    "HOSPITALITY": ("hospitality-service", "Restaurants and bars, menus, table reservations, POS bills, member charges and "
                                           "club events with bookings."),
    "INVENTORY": ("inventory-service", "Stock items, locations, receipts, issues, transfers, stocktake adjustments and "
                                       "reorder points."),
    "PROCUREMENT": ("procurement-service", "Suppliers, requisitions, purchase orders and goods receipts."),
    "AP": ("finance-ap-service", "Supplier invoices with three-way match, approvals, payment runs and payables ageing."),
    "AR": ("finance-ar-service", "Customer invoices (imported from the modules' receivables or raised in AR), receipts, "
                                 "returned cheques and receivables ageing."),
    "TREASURY": ("treasury-service", "Bank accounts, statement lines, bank charges and interest, and bank reconciliations."),
}

ICONS = {"CORE": "bi-buildings", "GL": "bi-journal-text", "HORSE": "bi-postcard-heart", "PARTICIPANT": "bi-person-badge",
         "RACING": "bi-flag", "WAGERING": "bi-ticket-perforated", "PRIZE": "bi-trophy", "MEMBERSHIP": "bi-people",
         "HOSPITALITY": "bi-cup-hot", "INVENTORY": "bi-box-seam", "PROCUREMENT": "bi-cart-check", "AP": "bi-receipt",
         "AR": "bi-cash-coin", "TREASURY": "bi-bank"}

# what each Python package does in TurfBot
PURPOSE = {
    "flask": "Web framework: app factory, blueprints, Jinja templates, the streaming (Server-Sent Events) chat endpoint.",
    "requests": "HTTP client for Keycloak (token, JWKS, end-session) and the fourteen ERP REST APIs.",
    "pyjwt": "Verifies the Keycloak ID token (RS256 signature against the realm's JWKS, issuer, audience, nonce).",
    "pymysql": "MySQL driver for the chatbot schema: conversations, messages, tool calls and token usage.",
    "python-dotenv": "Loads the settings from chatbot/.env.",
    "anthropic": "Official Anthropic SDK - the Messages API client underneath langchain-anthropic.",
    "langchain-anthropic": "ChatAnthropic: Claude with tool use, streaming, prompt caching and token usage reporting.",
    "langchain-core": "Message types (Human / AI / Tool messages) and the tool-binding interface.",
    "langgraph": "The agent as a state graph: an agent node and a tools node in a loop until Claude answers.",
    "openpyxl": "Excel downloads of every lookup's full result and of the usage reports.",
    "gunicorn": "Production WSGI server (threaded workers keep the SSE streams open).",
    "pytest": "Test suite: PKCE, tools, the graph against a fake Messages API, usage, and the Flask app on MySQL.",
}


def requirements() -> list[dict]:
    rows = []
    if not REQUIREMENTS.exists():
        return rows
    for line in REQUIREMENTS.read_text(encoding="utf-8").splitlines():
        line = line.strip()
        if not line or line.startswith("#"):
            continue
        m = re.match(r"^([A-Za-z0-9_.\-]+)(\[[^\]]+\])?\s*(==|>=|~=)?\s*([^\s;#]*)", line)
        if not m:
            continue
        name = m.group(1)
        rows.append({"name": name + (m.group(2) or ""), "version": m.group(4) or "", "purpose": PURPOSE.get(name.lower(), "")})
    return rows


def modules() -> list[dict]:
    out = []
    for code, (url, name) in MODULES.items():
        service, text = SERVICES.get(code, (code.lower(), ""))
        tools = [t for t in REGISTRY.values() if t.module == code]
        out.append({"code": code, "name": name, "port": url.rsplit(":", 1)[-1], "service": service, "text": text,
                    "icon": ICONS.get(code, "bi-grid"),
                    "tools": [{"name": t.name, "description": t.description.split(". ")[0].rstrip("."),
                               "audit": t.roles is not None} for t in tools]})
    return out


@bp.get("/")
def landing():
    cfg = current_app.config["TURFBOT"]
    mods = modules()
    return render_template("landing.html", modules=mods, deps=requirements(), tool_count=len(REGISTRY),
                           audit_count=sum(1 for t in REGISTRY.values() if t.roles is not None),
                           signed_in=current_user() is not None, cfg=cfg)
