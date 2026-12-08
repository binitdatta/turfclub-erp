"""The fake ERP (tests/fakes.py) and a fake Keycloak behind a real HTTP server, so the REAL ApiClient and the REAL
ServiceTokenProvider talk HTTP to them exactly as they talk to the Spring Boot services and Keycloak:

  GET  /realms/turfclub/.well-known/openid-configuration
  POST /realms/turfclub/protocol/openid-connect/token     client credentials (HTTP Basic) -> a JWT-shaped access token
  ANY  /m/<MODULE>/api/v1/<path>                          -> FakeErp, as the service account named in the token

Point the workforce at it with KEYCLOAK_ISSUER = <url>/realms/turfclub and <MODULE>_URL = <url>/m/<MODULE>.
"""
from __future__ import annotations

import base64
import json
import threading
import time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import parse_qsl, urlsplit

from workforce.config import MODULES
from workforce.platform.api import ApiError

from .fakes import FakeErp

ROLES = {"ai-replenisher": ["SVC_READ", "SVC_REQUISITION_CREATE"]}


def b64(data: dict) -> str:
    return base64.urlsafe_b64encode(json.dumps(data).encode()).rstrip(b"=").decode()


def fake_jwt(client_id: str) -> str:
    now = int(time.time())
    payload = {"iss": "fake-keycloak", "azp": client_id, "sub": f"svc-{client_id}",
               "preferred_username": f"service-account-{client_id}", "iat": now, "exp": now + 300,
               "realm_access": {"roles": ROLES.get(client_id, ["SVC_READ"])}}
    return f"{b64({'alg': 'RS256', 'typ': 'JWT'})}.{b64(payload)}.c2lnbmF0dXJl"


class FakeHttpErp:
    def __init__(self, erp: FakeErp | None = None):
        self.erp = erp or FakeErp()
        self.token_requests = 0
        fake = self

        class Handler(BaseHTTPRequestHandler):
            def log_message(self, *args):  # quiet
                pass

            def _send(self, status: int, body, content_type: str = "application/json"):
                data = json.dumps(body).encode() if not isinstance(body, bytes) else body
                self.send_response(status)
                self.send_header("Content-Type", content_type)
                self.send_header("Content-Length", str(len(data)))
                self.end_headers()
                self.wfile.write(data)

            def _client(self) -> str | None:
                auth = self.headers.get("Authorization", "")
                if not auth.startswith("Bearer "):
                    return None
                try:
                    payload = auth[7:].split(".")[1]
                    return json.loads(base64.urlsafe_b64decode(payload + "=" * (-len(payload) % 4)))["azp"]
                except Exception:  # noqa: BLE001
                    return None

            def _erp(self, method: str):
                parts = urlsplit(self.path)
                segs = parts.path.split("/")              # ['', 'm', MODULE, 'api', 'v1', ...]
                client = self._client()
                if client is None:
                    return self._send(401, {"detail": "no bearer token"})
                module, path = segs[2], "/" + "/".join(segs[5:])
                api = fake.erp.client(client)
                try:
                    if method == "GET":
                        result = api.get(module, path, dict(parse_qsl(parts.query)))
                    else:
                        length = int(self.headers.get("Content-Length", 0))
                        result = api.post(module, path, json.loads(self.rfile.read(length) or b"{}"))
                except ApiError as e:
                    return self._send(e.status or 503, {"detail": str(e)})
                self._send(201 if method == "POST" else 200, result)

            def do_GET(self):
                if self.path.endswith("/.well-known/openid-configuration"):
                    base = f"http://127.0.0.1:{fake.server.server_address[1]}/realms/turfclub"
                    return self._send(200, {"issuer": base, "token_endpoint": f"{base}/protocol/openid-connect/token",
                                            "jwks_uri": f"{base}/protocol/openid-connect/certs"})
                return self._erp("GET")

            def do_POST(self):
                if self.path.endswith("/protocol/openid-connect/token"):
                    length = int(self.headers.get("Content-Length", 0))
                    self.rfile.read(length)
                    client_id = base64.b64decode(self.headers["Authorization"][6:]).decode().split(":")[0]
                    fake.token_requests += 1
                    return self._send(200, {"access_token": fake_jwt(client_id), "expires_in": 300,
                                            "token_type": "Bearer", "scope": "profile email"})
                return self._erp("POST")

        self.server = ThreadingHTTPServer(("127.0.0.1", 0), Handler)
        self.url = f"http://127.0.0.1:{self.server.server_address[1]}"
        self.thread = threading.Thread(target=self.server.serve_forever, daemon=True)

    def env(self) -> dict[str, str]:
        return {f"{code}_URL": f"{self.url}/m/{code}" for code in MODULES}

    def __enter__(self) -> "FakeHttpErp":
        self.thread.start()
        return self

    def __exit__(self, *exc) -> None:
        self.server.shutdown()
        self.server.server_close()
