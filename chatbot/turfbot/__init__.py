"""Rollingstone Turf Club ERP - TurfBot, the LangGraph assistant on the Anthropic Messages API (Stage 9)."""
from __future__ import annotations

import logging
import os
from datetime import timedelta
from pathlib import Path

from dotenv import load_dotenv
from flask import Flask, jsonify, render_template, request

from .config import Config

__version__ = "9.0.0"


def create_app(config: Config | None = None, **overrides) -> Flask:
    """App factory. `config` and keyword overrides are for tests (e.g. agent_model_factory=..., api_client=...)."""
    load_dotenv(Path(__file__).resolve().parent.parent / ".env")
    cfg = config or Config()

    app = Flask(__name__)
    app.config.update(
        TURFBOT=cfg,
        SECRET_KEY=cfg.SECRET_KEY,
        SESSION_COOKIE_NAME=cfg.SESSION_COOKIE_NAME,
        SESSION_COOKIE_HTTPONLY=True,
        SESSION_COOKIE_SAMESITE="Lax",
        SESSION_COOKIE_SECURE=cfg.BASE_URL.startswith("https://"),
        PERMANENT_SESSION_LIFETIME=timedelta(hours=cfg.SESSION_HOURS),
        JSON_SORT_KEYS=False,
    )
    app.config.update(overrides)

    logging.basicConfig(level=os.environ.get("LOG_LEVEL", "INFO"),
                        format="%(asctime)s %(levelname)-5s [%(name)s] %(message)s")

    from .integration import init_integration
    init_integration(app)

    from .auth.routes import bp as auth_bp
    from .chat.routes import bp as chat_bp
    from .admin.routes import bp as admin_bp
    from .home.routes import bp as home_bp
    app.register_blueprint(home_bp)
    app.register_blueprint(auth_bp)
    app.register_blueprint(chat_bp)
    app.register_blueprint(admin_bp)

    from .auth.session import current_user

    @app.context_processor
    def inject_globals():
        return {"user": current_user(), "app_version": __version__, "model_name": cfg.ANTHROPIC_MODEL}

    @app.get("/health")
    def health():
        return jsonify(status="UP", service="turfbot", version=__version__, model=cfg.ANTHROPIC_MODEL)

    def _wants_json() -> bool:
        return request.path.startswith("/api/") or request.accept_mimetypes.best == "application/json"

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
            return jsonify(error="server_error", message="Something went wrong on the TurfBot side."), 500
        return render_template("error.html", code=500, title="Something went wrong",
                               message="TurfBot hit an unexpected error. The details are in its log."), 500

    return app
