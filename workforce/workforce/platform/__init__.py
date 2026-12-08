"""The shared platform every AI employee runs on: Keycloak (one service account per employee), the ERP REST client,
the read-tool framework and the mailer. Built once per process (web or worker) and handed to the engine."""
from __future__ import annotations

import threading
from typing import Any

from .api import ApiClient, ApiError
from .keycloak import KeycloakError, KeycloakMetadata, ServiceTokenProvider
from .mailer import Mailer, MailError
from .wire import instrument_session

__all__ = ["ApiClient", "ApiError", "KeycloakError", "KeycloakMetadata", "ServiceTokenProvider", "Mailer", "MailError",
           "Platform"]


class Platform:
    """Keycloak metadata plus one ApiClient per AI employee (keyed by its Keycloak client id), created lazily.

    `api_factory(client_id, secret)` replaces the real client in tests (a FakeApi per employee)."""

    def __init__(self, cfg, metadata: KeycloakMetadata | None = None, api_factory=None, mailer: Mailer | None = None):
        self.cfg = cfg
        self.metadata = metadata or KeycloakMetadata(cfg.KEYCLOAK_ISSUER, cfg.HTTP_TIMEOUT)
        self.mailer = mailer or Mailer(cfg)
        self._factory = api_factory
        self._clients: dict[str, Any] = {}
        self._lock = threading.Lock()

    def api_for(self, client_id: str, secret: str) -> Any:
        with self._lock:
            client = self._clients.get(client_id)
            if client is None:
                if self._factory is not None:
                    client = self._factory(client_id, secret)
                else:
                    tokens = ServiceTokenProvider(self.metadata, client_id, secret, self.cfg.HTTP_TIMEOUT)
                    client = ApiClient(self.cfg, tokens, client_id)
                    if getattr(self.cfg, "CAPTURE_ERP", True):     # records only inside a run (platform/wire.py)
                        instrument_session(client.session, "ERP")
                        instrument_session(tokens.session, "KEYCLOAK")
                        instrument_session(self.metadata.session, "KEYCLOAK")
                self._clients[client_id] = client
            return client
