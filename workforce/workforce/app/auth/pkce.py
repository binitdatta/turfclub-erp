"""PKCE helpers. The code_verifier and nonce travel inside the signed, time-limited `state` parameter,
so no server-side or cookie storage is needed between /login and /callback."""
from __future__ import annotations

import base64
import hashlib
import secrets
from urllib.parse import urlparse

from itsdangerous import BadSignature, SignatureExpired, URLSafeTimedSerializer

STATE_SALT = "workforce-pkce"
STATE_MAX_AGE_SECONDS = 600


class StateError(ValueError):
    pass


def new_verifier() -> str:
    return secrets.token_urlsafe(64)[:96]  # 43..128 characters of the unreserved alphabet


def challenge(verifier: str) -> str:
    digest = hashlib.sha256(verifier.encode("ascii")).digest()
    return base64.urlsafe_b64encode(digest).rstrip(b"=").decode("ascii")


def safe_next(target: str | None) -> str:
    """Only same-site relative paths, never //host or absolute URLs (open-redirect guard)."""
    if not target:
        return "/"
    parsed = urlparse(target)
    if parsed.scheme or parsed.netloc or not target.startswith("/") or target.startswith("//") or "\\" in target:
        return "/"
    return target


def dump_state(secret_key: str, verifier: str, nonce: str, next_url: str) -> str:
    return URLSafeTimedSerializer(secret_key, salt=STATE_SALT).dumps({"cv": verifier, "n": nonce, "next": safe_next(next_url)})


def load_state(secret_key: str, state: str | None, max_age: int = STATE_MAX_AGE_SECONDS) -> dict:
    if not state:
        raise StateError("The sign-in response has no state parameter.")
    try:
        data = URLSafeTimedSerializer(secret_key, salt=STATE_SALT).loads(state, max_age=max_age)
    except SignatureExpired as e:
        raise StateError("The sign-in took longer than 10 minutes. Please sign in again.") from e
    except BadSignature as e:
        raise StateError("The sign-in response was not issued by the AI Workforce app.") from e
    if not isinstance(data, dict) or not data.get("cv") or not data.get("n"):
        raise StateError("The sign-in state is incomplete.")
    data["next"] = safe_next(data.get("next"))
    return data
