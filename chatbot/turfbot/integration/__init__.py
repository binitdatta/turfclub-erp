"""Keycloak discovery, the svc-chatbot service token and the ERP REST client, wired once per app."""
from __future__ import annotations

from flask import Flask, current_app

from .api import ApiClient, ApiError
from .keycloak import KeycloakMetadata, ServiceTokenProvider

__all__ = ["ApiClient", "ApiError", "KeycloakMetadata", "ServiceTokenProvider", "init_integration", "keycloak", "api_client"]


def init_integration(app: Flask) -> None:
    cfg = app.config["TURFBOT"]
    meta = app.config.get("keycloak_metadata") or KeycloakMetadata(cfg.KEYCLOAK_ISSUER, cfg.HTTP_TIMEOUT)
    tokens = app.config.get("service_tokens") or ServiceTokenProvider(meta, cfg.SVC_CLIENT_ID, cfg.SVC_CLIENT_SECRET, cfg.HTTP_TIMEOUT)
    client = app.config.get("api_client") or ApiClient(cfg, tokens)
    app.extensions["turfbot.keycloak"] = meta
    app.extensions["turfbot.tokens"] = tokens
    app.extensions["turfbot.api"] = client


def keycloak() -> KeycloakMetadata:
    return current_app.extensions["turfbot.keycloak"]


def api_client() -> ApiClient:
    return current_app.extensions["turfbot.api"]
