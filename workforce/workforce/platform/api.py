"""REST client for the ERP services' /api/v1 endpoints, authenticated as ONE AI employee's service account.

Every AI employee gets its own ApiClient with its own ServiceTokenProvider (client credentials of e.g. ai-replenisher),
so the ERP sees - and audits - service-account-ai-replenisher as the actor, and Keycloak's roles decide what it may do:
SVC_READ for the read APIs and exactly one write role for its job. A write the employee is not entitled to is refused
by the ERP itself (HTTP 403), whatever the model asked for.
"""
from __future__ import annotations

import logging
import uuid
from typing import Any

import requests

from .keycloak import KeycloakError

log = logging.getLogger(__name__)


class ApiError(RuntimeError):
    """A failure the model (or the run report) can explain: service down, not found, refused, rejected."""

    def __init__(self, message: str, status: int | None = None, body: Any = None):
        super().__init__(message)
        self.status = status
        self.body = body


class ApiClient:
    def __init__(self, cfg, tokens, client_id: str):
        self.cfg = cfg
        self.tokens = tokens
        self.client_id = client_id
        self.session = requests.Session()

    def get(self, module: str, path: str, params: dict[str, Any] | None = None, request_id: str | None = None) -> Any:
        clean = {k: v for k, v in (params or {}).items() if v not in (None, "")}
        return self._call("GET", module, path, request_id, params=clean)

    def post(self, module: str, path: str, body: dict[str, Any], request_id: str | None = None) -> Any:
        return self._call("POST", module, path, request_id, json=body)

    def _call(self, method: str, module: str, path: str, request_id: str | None, **kwargs) -> Any:
        base = self.cfg.module_url(module)
        url = f"{base}/api/v1{path}"
        rid = request_id or f"{self.client_id}-{uuid.uuid4().hex[:16]}"
        name = self.cfg.module_name(module)
        resp = None
        for attempt in (1, 2):
            try:
                token = self.tokens.token(force_refresh=attempt == 2)
            except KeycloakError as e:
                raise ApiError(str(e)) from e
            try:
                resp = self.session.request(method, url, timeout=self.cfg.HTTP_TIMEOUT,
                                            headers={"Authorization": f"Bearer {token}", "Accept": "application/json",
                                                     "X-Request-Id": rid}, **kwargs)
            except requests.ConnectionError as e:
                raise ApiError(f"The {name} service is not running or not reachable at {base}.") from e
            except requests.Timeout as e:
                raise ApiError(f"The {name} service did not answer within {self.cfg.HTTP_TIMEOUT} seconds.") from e
            if resp.status_code == 401 and attempt == 1:
                continue  # token revoked or realm restarted: fetch a new one once
            break
        log.info("%s %s %s as %s -> %s", method, module, resp.url, self.client_id, resp.status_code)
        if resp.status_code in (200, 201):
            return resp.json() if resp.content else None
        detail = _detail(resp)
        if resp.status_code == 404:
            raise ApiError(f"{name}: not found ({detail or path}).", 404, _body(resp))
        if resp.status_code in (401, 403):
            raise ApiError(f"{name} refused {self.client_id} (HTTP {resp.status_code}). The service account does not have the "
                           f"Keycloak role this needs.", resp.status_code, _body(resp))
        if resp.status_code in (400, 409, 422):
            raise ApiError(f"{name} rejected the request: {detail or 'invalid request'}.", resp.status_code, _body(resp))
        raise ApiError(f"{name} answered HTTP {resp.status_code}: {detail or 'server error'}.", resp.status_code, _body(resp))


def _body(resp: requests.Response) -> Any:
    try:
        return resp.json()
    except ValueError:
        return resp.text[:500] if resp.text else None


def _detail(resp: requests.Response) -> str | None:
    body = _body(resp)
    if isinstance(body, dict):
        return body.get("detail") or body.get("message") or body.get("error") or body.get("title")
    return body if isinstance(body, str) else None
