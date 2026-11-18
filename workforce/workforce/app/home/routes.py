"""The public landing page (/): what the AI Workforce is, the AI employees, how a run works, the human-in-the-loop
controls, security, the architecture and the technology. No sign-in needed - it shows no ERP data."""
from __future__ import annotations

import re
from pathlib import Path

from flask import Blueprint, current_app, render_template

from ..access import cfg, roster
from ..auth.session import current_user
from ...config import MODULES
from ...engine.scheduler import next_cron

bp = Blueprint("home", __name__)

ROOT = Path(__file__).resolve().parents[3]
REQUIREMENTS = ROOT / "requirements.txt"
ARCHITECTURE = Path(__file__).resolve().parents[1] / "static" / "img" / "architecture.png"

PURPOSE = {
    "flask": "Web framework: app factory, blueprints, Jinja templates for the inbox, roster, activity and usage pages.",
    "flask-wtf": "Forms and CSRF protection on every state-changing request (approve, reject, run now, switch on / off).",
    "requests": "HTTP client for Keycloak (discovery, tokens, JWKS) and the fourteen ERP REST APIs.",
    "pyjwt": "Verifies the Keycloak ID and access tokens of the people who sign in (RS256 against the realm's JWKS).",
    "pymysql": "MySQL driver for the workforce schema: roster, runs, steps, tool calls, approvals, actions, letters, usage.",
    "python-dotenv": "Loads the settings from workforce/.env.",
    "anthropic": "Official Anthropic SDK - the Messages API client underneath langchain-anthropic.",
    "langchain-anthropic": "ChatAnthropic: Claude with tool use, forced tool choice, prompt caching and token usage.",
    "langchain-core": "Message types and the tool-binding interface.",
    "langgraph": "Each AI employee's work as a state graph: prepare, investigate, plan, act, interrupt for approval, report.",
    "langgraph-checkpoint-mysql": "PyMySQLSaver: every run is a checkpointed LangGraph thread in MySQL, so a run paused for "
                                  "approval survives restarts and resumes in whichever process records the decision.",
    "apscheduler": "The 24/7 clock: working-hours schedules (cron), watch polling, escalation and expiry of approvals.",
    "openpyxl": "Excel export of the usage and cost dashboard.",
    "gunicorn": "Production WSGI server.",
    "pytest": "Tests: the policies, the graph against a fake Messages API, interrupt / resume on MySQL, and every page.",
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
        if m:
            name = m.group(1)
            rows.append({"name": name + (m.group(2) or ""), "version": m.group(4) or "", "purpose": PURPOSE.get(name.lower(), "")})
    return rows


def employees() -> list[dict]:
    c = cfg()
    out = []
    for e in roster().values():
        watch = e.watch_interval(c)
        out.append({"e": e, "cron": e.cron(c), "next": next_cron(e.cron(c), c.CLUB_TIMEZONE), "watch": watch,
                    "tools": e.toolbox.list(), "reads": [(m, MODULES[m][1]) for m in e.reads], "settings": e.settings(c)})
    return out


@bp.get("/")
def landing():
    staff = employees()
    return render_template("landing.html", employees=staff, deps=requirements(), has_architecture=ARCHITECTURE.exists(),
                           tool_count=sum(len(x["tools"]) for x in staff),
                           signed_in=current_user() is not None, cfg=current_app.config["WORKFORCE"])
