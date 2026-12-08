"""Keycloak OIDC metadata (discovery + JWKS) and the client-credentials token of each AI employee's service account."""
from __future__ import annotations

import logging
import threading
import time
from typing import Any

import jwt
import requests

log = logging.getLogger(__name__)


class KeycloakError(RuntimeError):
    pass


class KeycloakMetadata:
    """Caches the realm's /.well-known/openid-configuration for an hour and verifies tokens against its JWKS."""

    TTL_SECONDS = 3600

    def __init__(self, issuer: str, timeout: int = 15):
        self.issuer = issuer.rstrip("/")
        self.timeout = timeout
        self._doc: dict[str, Any] | None = None
        self._loaded_at = 0.0
        self._jwks: jwt.PyJWKClient | None = None
        self._lock = threading.Lock()
        self.session = requests.Session()       # platform/wire.py may mount a recording adapter on it

    def document(self) -> dict[str, Any]:
        with self._lock:
            if self._doc is None or time.time() - self._loaded_at > self.TTL_SECONDS:
                url = f"{self.issuer}/.well-known/openid-configuration"
                try:
                    resp = self.session.get(url, timeout=self.timeout)
                    resp.raise_for_status()
                except requests.RequestException as e:
                    raise KeycloakError(f"Keycloak is not reachable at {url} ({e.__class__.__name__})") from e
                self._doc = resp.json()
                self._loaded_at = time.time()
                self._jwks = jwt.PyJWKClient(self._doc["jwks_uri"], cache_keys=True, lifespan=self.TTL_SECONDS,
                                             timeout=self.timeout)
            return self._doc

    def endpoint(self, name: str) -> str:
        return self.document()[name]

    def verify(self, token: str, audience: str | None = None, nonce: str | None = None) -> dict[str, Any]:
        """Verifies signature, issuer, expiry (and audience / nonce when given) and returns the claims."""
        self.document()
        try:
            key = self._jwks.get_signing_key_from_jwt(token)
            claims = jwt.decode(token, key.key, algorithms=["RS256", "RS384", "RS512", "PS256", "ES256"],
                                audience=audience, issuer=self.issuer, leeway=30,
                                options={"verify_aud": audience is not None, "require": ["exp", "iat", "iss"]})
        except jwt.PyJWTError as e:
            raise KeycloakError(f"Token rejected: {e}") from e
        if nonce is not None and claims.get("nonce") != nonce:
            raise KeycloakError("Token rejected: nonce mismatch")
        return claims


class ServiceTokenProvider:
    """One AI employee's access token (client credentials, e.g. ai-replenisher), cached until 30 seconds before it
    expires. Thread-safe. Each employee has its own provider, so it can only ever act with its own roles."""

    def __init__(self, metadata: KeycloakMetadata, client_id: str, client_secret: str, timeout: int = 15):
        self.metadata = metadata
        self.client_id = client_id
        self.client_secret = client_secret
        self.timeout = timeout
        self._token: str | None = None
        self._expires_at = 0.0
        self._lock = threading.Lock()
        self.session = requests.Session()       # platform/wire.py may mount a recording adapter on it

    def token(self, force_refresh: bool = False) -> str:
        with self._lock:
            if force_refresh or self._token is None or time.time() >= self._expires_at:
                url = self.metadata.endpoint("token_endpoint")
                try:
                    resp = self.session.post(url, data={"grant_type": "client_credentials"},
                                         auth=(self.client_id, self.client_secret), timeout=self.timeout)
                except requests.RequestException as e:
                    raise KeycloakError(f"Keycloak is not reachable at {url} ({e.__class__.__name__})") from e
                if resp.status_code != 200:
                    raise KeycloakError(f"Keycloak refused the {self.client_id} credentials (HTTP {resp.status_code}): "
                                        f"{resp.text[:200]}")
                body = resp.json()
                self._token = body["access_token"]
                self._expires_at = time.time() + max(int(body.get("expires_in", 300)) - 30, 10)
                log.debug("Fetched %s service token (expires in %ss)", self.client_id, body.get("expires_in"))
            return self._token
