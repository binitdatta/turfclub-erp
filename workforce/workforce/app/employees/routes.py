"""The roster: every AI employee with its service account, roles, schedule, autonomy rules and recent work; "Run now"
and the on / off switch."""
from __future__ import annotations

from flask import Blueprint, abort, current_app, flash, redirect, render_template, url_for

from ...config import MODULES
from ...engine.runner import RunBusy
from ...engine.scheduler import next_cron
from ..access import cfg, db, engine, require_visible, roster, store, visible_codes
from ..auth.session import current_user, login_required, roles_required
from ..forms import ActionForm

bp = Blueprint("employees", __name__)


def _stats(code: str) -> dict:
    row = db().one(
        "SELECT (SELECT COUNT(*) FROM run WHERE employee_code = %s AND created_at >= UTC_TIMESTAMP() - INTERVAL 30 DAY) AS runs, "
        "(SELECT COUNT(*) FROM action WHERE employee_code = %s AND status = 'DONE' AND created_at >= UTC_TIMESTAMP() - INTERVAL 30 DAY) AS done, "
        "(SELECT COUNT(*) FROM action WHERE employee_code = %s AND status = 'DONE' AND mode = 'AUTO' AND created_at >= UTC_TIMESTAMP() - INTERVAL 30 DAY) AS auto_done, "
        "(SELECT COUNT(*) FROM approval WHERE employee_code = %s AND status = 'PENDING') AS pending, "
        "(SELECT COALESCE(SUM(cost_usd), 0) FROM llm_usage WHERE employee_code = %s AND created_at >= UTC_TIMESTAMP() - INTERVAL 30 DAY) AS cost",
        (code, code, code, code, code))
    last = db().one("SELECT id, status, created_at, summary FROM run WHERE employee_code = %s ORDER BY id DESC LIMIT 1", (code,))
    return {**(row or {}), "last": last}


def _card(e) -> dict:
    c = cfg()
    rows = store().roster_rows()
    sched = current_app.extensions.get("workforce.scheduler")
    return {"e": e, "row": rows.get(e.code) or {}, "cron": e.cron(c), "next": next_cron(e.cron(c), c.CLUB_TIMEZONE),
            "watch": e.watch_interval(c), "settings": e.settings(c), "stats": _stats(e.code),
            "reads": [(m, MODULES[m][1]) for m in e.reads], "scheduler": "leader" if sched and sched.leader else
            "standby" if sched else "off"}


@bp.get("/employees")
@login_required
def index():
    user = current_user()
    codes = visible_codes(user)
    if not codes:
        abort(403)
    return render_template("employees.html", cards=[_card(roster()[c]) for c in codes], form=ActionForm())


@bp.get("/employees/<code>")
@login_required
def detail(code: str):
    user = current_user()
    require_visible(user, code)
    e = roster()[code]
    runs = db().query("SELECT r.*, (SELECT COALESCE(SUM(cost_usd), 0) FROM llm_usage u WHERE u.run_id = r.id) AS cost "
                      "FROM run r WHERE employee_code = %s ORDER BY id DESC LIMIT 25", (code,))
    return render_template("employee.html", card=_card(e), runs=runs, tools=e.toolbox.list(), form=ActionForm())


@bp.post("/employees/<code>/run")
@login_required
def run_now(code: str):
    user = current_user()
    require_visible(user, code)
    e = roster()[code]
    if not e.can_operate(user):
        abort(403)
    if not ActionForm().validate_on_submit():
        abort(400)
    try:
        run_id = engine().start(code, "MANUAL", user.username)
    except RunBusy as ex:
        flash(str(ex), "warning")
        return redirect(url_for("employees.detail", code=code))
    store().activity(user.username, user.name, "RUN_NOW", code, run_id, None, f"Started run #{run_id} of {e.name} by hand")
    flash(f"{e.name} started run #{run_id}.", "success")
    return redirect(url_for("activity.run", run_id=run_id))


@bp.post("/employees/<code>/toggle")
@roles_required("TC_ADMIN")
def toggle(code: str):
    user = current_user()
    if code not in roster():
        abort(404)
    if not ActionForm().validate_on_submit():
        abort(400)
    e = roster()[code]
    enabled = not store().is_enabled(code)
    store().set_enabled(code, enabled, user.username)
    store().activity(user.username, user.name, "ENABLED" if enabled else "DISABLED", code, None, None,
                     f"{e.name} ({e.title}) switched {'on' if enabled else 'off'}")
    flash(f"{e.name} is now {'on - it works to its schedule again' if enabled else 'off - no scheduled or watch runs'}.", "success")
    return redirect(url_for("employees.index"))
