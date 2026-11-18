"""/login -> Keycloak (turfclub-web, PKCE S256) -> /callback -> session; /logout ends the Keycloak session too."""
from __future__ import annotations

import logging
import secrets
from urllib.parse import urlencode

import requests
from flask import Blueprint, current_app, redirect, render_template, request, session, url_for

from ...platform.keycloak import KeycloakError
from . import pkce
from .session import User, current_user, roles_from_claims

log = logging.getLogger(__name__)
bp = Blueprint("auth", __name__)


def _cfg():
    return current_app.config["WORKFORCE"]


def _redirect_uri() -> str:
    return f"{_cfg().BASE_URL.rstrip('/')}{url_for('auth.callback')}"


def keycloak():
    return current_app.extensions["workforce.platform"].metadata


def _fail(title: str, message: str, code: int = 400):
    return render_template("error.html", code=code, title=title, message=message, show_login=True), code


@bp.get("/login")
def login():
    if current_user() is not None:
        return redirect(pkce.safe_next(request.args.get("next") or "/inbox"))
    cfg = _cfg()
    verifier = pkce.new_verifier()
    nonce = secrets.token_urlsafe(24)
    state = pkce.dump_state(cfg.SECRET_KEY, verifier, nonce, request.args.get("next") or "/inbox")
    try:
        authorize = keycloak().endpoint("authorization_endpoint")
    except KeycloakError as e:
        return _fail("Keycloak is unavailable", str(e), 503)
    query = urlencode({"response_type": "code", "client_id": cfg.KEYCLOAK_CLIENT_ID, "redirect_uri": _redirect_uri(),
                       "scope": "openid profile email", "state": state, "nonce": nonce,
                       "code_challenge": pkce.challenge(verifier), "code_challenge_method": "S256"})
    return redirect(f"{authorize}?{query}")


@bp.get("/callback")
def callback():
    cfg = _cfg()
    if request.args.get("error"):
        return _fail("Sign-in was not completed", request.args.get("error_description") or request.args["error"])
    try:
        state = pkce.load_state(cfg.SECRET_KEY, request.args.get("state"))
    except pkce.StateError as e:
        return _fail("Sign-in could not be verified", str(e))
    code = request.args.get("code")
    if not code:
        return _fail("Sign-in could not be verified", "Keycloak did not return an authorization code.")
    meta = keycloak()
    try:
        resp = requests.post(meta.endpoint("token_endpoint"), timeout=cfg.HTTP_TIMEOUT, data={
            "grant_type": "authorization_code", "code": code, "redirect_uri": _redirect_uri(),
            "client_id": cfg.KEYCLOAK_CLIENT_ID, "code_verifier": state["cv"]})
    except (requests.RequestException, KeycloakError) as e:
        return _fail("Keycloak is unavailable", f"The token exchange failed: {e}", 503)
    if resp.status_code != 200:
        log.warning("Token exchange refused: %s %s", resp.status_code, resp.text[:300])
        return _fail("Sign-in could not be verified", "Keycloak refused the authorization code. Please sign in again.")
    tokens = resp.json()
    try:
        id_claims = meta.verify(tokens["id_token"], audience=cfg.KEYCLOAK_CLIENT_ID, nonce=state["n"])
        access_claims = meta.verify(tokens["access_token"])
    except (KeyError, KeycloakError) as e:
        return _fail("Sign-in could not be verified", str(e))
    user = User(username=access_claims.get("preferred_username") or id_claims.get("preferred_username") or id_claims["sub"],
                name=id_claims.get("name") or id_claims.get("preferred_username") or "",
                email=id_claims.get("email"),
                roles=roles_from_claims(access_claims))
    session.clear()
    session.permanent = True
    session["user"] = user.to_session()
    session["id_token"] = tokens["id_token"]
    log.info("Signed in %s with roles %s", user.username, sorted(user.roles))
    return redirect(state["next"])


@bp.post("/logout")
def logout():
    id_token = session.get("id_token")
    session.clear()
    cfg = _cfg()
    home = f"{cfg.BASE_URL.rstrip('/')}{url_for('auth.signed_out')}"
    try:
        end_session = keycloak().endpoint("end_session_endpoint")
    except KeycloakError:
        return redirect(home)
    params = {"post_logout_redirect_uri": home, "client_id": cfg.KEYCLOAK_CLIENT_ID}
    if id_token:
        params["id_token_hint"] = id_token
    return redirect(f"{end_session}?{urlencode(params)}")


@bp.get("/signed-out")
def signed_out():
    return render_template("signed_out.html")
