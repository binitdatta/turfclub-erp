"""GET client for the ERP services' /api/v1 endpoints, authenticated as svc-chatbot."""
from __future__ import annotations

import logging
import uuid
from typing import Any

import requests

from .keycloak import KeycloakError

log = logging.getLogger(__name__)


class ApiError(RuntimeError):
    """A failure the model can explain to the user (service down, not found, refused)."""

    def __init__(self, message: str, status: int | None = None):
        super().__init__(message)
        self.status = status


class ApiClient:
    def __init__(self, cfg, tokens):
        self.cfg = cfg
        self.tokens = tokens
        self.session = requests.Session()

    def get(self, module: str, path: str, params: dict[str, Any] | None = None, request_id: str | None = None) -> Any:
        base = self.cfg.module_url(module)
        url = f"{base}/api/v1{path}"
        clean = {k: v for k, v in (params or {}).items() if v not in (None, "")}
        rid = request_id or f"turfbot-{uuid.uuid4().hex[:16]}"
        name = self.cfg.module_name(module)
        for attempt in (1, 2):
            try:
                token = self.tokens.token(force_refresh=attempt == 2)
            except KeycloakError as e:
                raise ApiError(str(e)) from e
            try:
                resp = self.session.get(url, params=clean, timeout=self.cfg.HTTP_TIMEOUT,
                                        headers={"Authorization": f"Bearer {token}", "Accept": "application/json",
                                                 "X-Request-Id": rid})
            except requests.ConnectionError as e:
                raise ApiError(f"The {name} service is not running or not reachable at {base}.") from e
            except requests.Timeout as e:
                raise ApiError(f"The {name} service did not answer within {self.cfg.HTTP_TIMEOUT} seconds.") from e
            if resp.status_code == 401 and attempt == 1:
                continue  # token revoked or realm restarted: fetch a new one once
            break
        log.info("GET %s %s -> %s", module, resp.url, resp.status_code)
        if resp.status_code == 200:
            return resp.json() if resp.content else None
        if resp.status_code == 404:
            raise ApiError(f"{name}: not found ({_detail(resp) or path}).", 404)
        if resp.status_code in (401, 403):
            raise ApiError(f"{name} refused the chatbot's service account (HTTP {resp.status_code}). "
                           f"Check that svc-chatbot has SVC_READ in Keycloak.", resp.status_code)
        if resp.status_code == 400:
            raise ApiError(f"{name} rejected the request: {_detail(resp) or 'bad parameters'}.", 400)
        raise ApiError(f"{name} answered HTTP {resp.status_code}: {_detail(resp) or 'server error'}.", resp.status_code)


def _detail(resp: requests.Response) -> str | None:
    try:
        body = resp.json()
    except ValueError:
        return resp.text[:200] if resp.text else None
    if isinstance(body, dict):
        return body.get("detail") or body.get("message") or body.get("error") or body.get("title")
    return None
