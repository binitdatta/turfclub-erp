"""Rollingstone Turf Club ERP - the AI Workforce: agentic AI employees that work 24/7 on the ERP, each with its own
Keycloak service account and least-privilege roles, and that ask a person before anything the policy reserves for one
(human-in-the-loop approvals on LangGraph interrupts checkpointed in MySQL). Stage 10."""
from __future__ import annotations

import atexit
import logging
import os
from datetime import timedelta
from pathlib import Path

from dotenv import load_dotenv
from flask import Flask, jsonify, render_template, request
from flask_wtf.csrf import CSRFError, CSRFProtect

from .config import Config

__version__ = "10.0.0"

csrf = CSRFProtect()


def create_app(config: Config | None = None, **overrides) -> Flask:
    """App factory. Keyword overrides are for tests: platform=..., model_factory=..., checkpointer_factory=...,
    keycloak_metadata=..., START_SCHEDULER=False."""
    load_dotenv(Path(__file__).resolve().parent.parent / ".env")
    cfg = config or Config()

    app = Flask(__name__, template_folder="app/templates", static_folder="app/static")
    app.config.update(
        WORKFORCE=cfg,
        SECRET_KEY=cfg.SECRET_KEY,
        SESSION_COOKIE_NAME=cfg.SESSION_COOKIE_NAME,
        SESSION_COOKIE_HTTPONLY=True,
        SESSION_COOKIE_SAMESITE="Lax",
        SESSION_COOKIE_SECURE=cfg.BASE_URL.startswith("https://"),
        PERMANENT_SESSION_LIFETIME=timedelta(hours=cfg.SESSION_HOURS),
        WTF_CSRF_TIME_LIMIT=None,          # the token lives as long as the session
        START_SCHEDULER=cfg.SCHEDULER == "embedded",
        JSON_SORT_KEYS=False,
    )
    app.config.update(overrides)

    logging.basicConfig(level=os.environ.get("LOG_LEVEL", "INFO"),
                        format="%(asctime)s %(levelname)-5s [%(name)s] %(message)s")
    logging.getLogger("apscheduler").setLevel(logging.WARNING)
    csrf.init_app(app)

    from .db import Database
    from .employees import load_roster
    from .engine.runner import Engine
    from .platform import Platform

    db = Database(cfg)
    platform = app.config.get("platform") or Platform(cfg, metadata=app.config.get("keycloak_metadata"))
    roster = load_roster()
    engine = Engine(cfg, db, platform, roster, model_factory=app.config.get("model_factory"),
                    checkpointer_factory=app.config.get("checkpointer_factory"))
    engine.setup()
    app.extensions["workforce.db"] = db
    app.extensions["workforce.platform"] = platform
    app.extensions["workforce.engine"] = engine
    app.extensions["workforce.scheduler"] = None
    if app.config["START_SCHEDULER"]:
        from .engine.scheduler import WorkforceScheduler
        scheduler = WorkforceScheduler(engine)
        scheduler.start()
        app.extensions["workforce.scheduler"] = scheduler
        atexit.register(scheduler.shutdown)
    atexit.register(engine.shutdown)

    from .app import filters
    filters.register(app)

    from .app.activity.routes import bp as activity_bp
    from .app.auth.routes import bp as auth_bp
    from .app.calls.routes import bp as calls_bp
    from .app.employees.routes import bp as employees_bp
    from .app.home.routes import bp as home_bp
    from .app.inbox.routes import bp as inbox_bp
    from .app.usage.routes import bp as usage_bp
    for bp in (home_bp, auth_bp, inbox_bp, employees_bp, activity_bp, calls_bp, usage_bp):
        app.register_blueprint(bp)

    from .app.auth.session import current_user
    from .app.access import pending_for

    @app.context_processor
    def inject_globals():
        user = current_user()
        return {"user": user, "app_version": __version__, "model_name": cfg.ANTHROPIC_MODEL, "roster": roster,
                "inbox_count": pending_for(user) if user else 0, "club_tz": cfg.CLUB_TIMEZONE}

    @app.get("/health")
    def health():
        sched = app.extensions.get("workforce.scheduler")
        return jsonify(status="UP", service="workforce", version=__version__, model=cfg.ANTHROPIC_MODEL,
                       employees=sorted(roster), scheduler=("leader" if sched and sched.leader else
                                                            "standby" if sched else "off"))

    def _wants_json() -> bool:
        return request.path.startswith("/api/") or request.accept_mimetypes.best == "application/json"

    @app.errorhandler(CSRFError)
    def csrf_error(err):
        return render_template("error.html", code=400, title="The form expired",
                               message="Your session or the page was too old. Go back, reload the page and try again."), 400

    @app.errorhandler(403)
    def forbidden(err):
        if _wants_json():
            return jsonify(error="forbidden", message="You do not have access to this."), 403
        return render_template("error.html", code=403, title="Access denied",
                               message="Your Keycloak roles do not include access to this page."), 403

    @app.errorhandler(404)
    def not_found(err):
        if _wants_json():
            return jsonify(error="not_found", message="Not found."), 404
        return render_template("error.html", code=404, title="Not found", message="That page does not exist."), 404

    @app.errorhandler(500)
    def server_error(err):
        app.logger.exception("Unhandled error", exc_info=getattr(err, "original_exception", err))
        if _wants_json():
            return jsonify(error="server_error", message="Something went wrong in the workforce app."), 500
        return render_template("error.html", code=500, title="Something went wrong",
                               message="The workforce app hit an unexpected error. The details are in its log."), 500

    return app
