"""Wire capture of everything else an AI employee sends over HTTP: the ERP REST calls and the Keycloak token requests.

The Claude calls are captured by ``capture.py`` (the anthropic SDK speaks httpx). The ERP client and the Keycloak
client speak ``requests``, so here a ``RecordingAdapter`` is mounted on their sessions. Nothing about a call changes:
the adapter passes it on and keeps a copy of the request and the response.

Who records what:

* ``Engine._invoke`` opens ``run_scope(sink)`` around the whole run - every HTTP call the run makes, in any node, goes
  to ``sink`` (which stores it in ``workforce.http_exchange``). Outside a scope (the web pages, TurfBot ...) nothing is
  recorded.
* The graph tags each call with where it happened: ``step(phase="tools", tool_use_id=..., tool_name=...)`` around a
  read tool, ``step(phase=..., action_key=...)`` around an ERP write, and every node runs inside ``step(phase=<node>)``.
* The watch prepares a worklist before a run exists; ``buffer_scope()`` keeps those calls and the scheduler stores them
  on the run they start.

Secrets never reach the table: ``Authorization`` headers are redacted (the bearer token's claims are kept, decoded,
so the audience can see WHO called with WHICH roles), and ``access_token`` / ``refresh_token`` / ``id_token`` /
``client_secret`` values in bodies are redacted.
"""
from __future__ import annotations

import base64
import contextlib
import functools
import json
import logging
import time
from contextvars import ContextVar
from dataclasses import dataclass, field
from datetime import datetime, timezone
from typing import Any, Callable, Iterator
from urllib.parse import parse_qsl, urlencode, urlsplit

from requests.adapters import HTTPAdapter

from .capture import Headers

log = logging.getLogger(__name__)

SECRET_FIELDS = {"access_token", "refresh_token", "id_token", "client_secret", "password", "token"}
SECRET_HEADERS = {"authorization", "proxy-authorization", "cookie", "set-cookie", "x-api-key"}


@dataclass
class WireCall:
    """One HTTP request / response pair between an AI employee and the ERP or Keycloak."""
    method: str
    url: str
    request_headers: dict[str, str]
    request_body: bytes
    started_at: datetime
    target: str = "ERP"                         # ERP / KEYCLOAK / OTHER
    phase: str | None = None                    # the graph node: prepare, tools, execute_auto, apply_decisions ...
    tool_use_id: str | None = None
    tool_name: str | None = None
    action_key: str | None = None
    auth_claims: dict[str, Any] | None = None   # the bearer token's claims (decoded, not verified - for teaching)
    started: float = field(default_factory=time.monotonic)
    ended: float | None = None
    status: int | None = None
    response_headers: dict[str, str] = field(default_factory=Headers)
    response_body: bytes = b""
    error: str | None = None

    @property
    def duration_ms(self) -> int | None:
        return int((self.ended - self.started) * 1000) if self.ended else None

    @property
    def query(self) -> list[tuple[str, str]]:
        return parse_qsl(urlsplit(self.url).query, keep_blank_values=True)


@dataclass
class _Scope:
    sink: Callable[[WireCall], None]
    tags: dict[str, Any] = field(default_factory=dict)


_SCOPE: ContextVar[_Scope | None] = ContextVar("workforce_wire_scope", default=None)
_TAGS: ContextVar[dict[str, Any]] = ContextVar("workforce_wire_tags", default={})


@contextlib.contextmanager
def run_scope(sink: Callable[[WireCall], None]) -> Iterator[None]:
    """Every HTTP call made inside the block (this thread / context) goes to ``sink``."""
    token = _SCOPE.set(_Scope(sink))
    try:
        yield
    finally:
        _SCOPE.reset(token)


@contextlib.contextmanager
def buffer_scope() -> Iterator[list[WireCall]]:
    """Like run_scope, but keeps the calls in a list - for work done before a run exists (the watch)."""
    calls: list[WireCall] = []
    with run_scope(calls.append):
        yield calls


@contextlib.contextmanager
def step(**tags: Any) -> Iterator[None]:
    """Tags the calls made inside the block: phase, tool_use_id, tool_name, action_key. Nested blocks add to the tags."""
    token = _TAGS.set({**_TAGS.get(), **{k: v for k, v in tags.items() if v is not None}})
    try:
        yield
    finally:
        _TAGS.reset(token)


def in_step(phase: str, fn: Callable) -> Callable:
    """Wraps a graph node so the calls it makes are tagged with its name."""
    @functools.wraps(fn)                # keeps the signature LangGraph inspects (state, config ...)
    def node(*args, **kwargs):
        with step(phase=phase):
            return fn(*args, **kwargs)
    return node


# ---------------------------------------------------------------------------------------------------------- redaction
def jwt_claims(token: str) -> dict[str, Any] | None:
    """The header and payload of a JWT, decoded WITHOUT verifying it (the ERP verifies; here we only show it)."""
    try:
        head, payload, _ = token.split(".")
        def part(p: str) -> dict:
            return json.loads(base64.urlsafe_b64decode(p + "=" * (-len(p) % 4)))
        return {"header": part(head), "payload": part(payload)}
    except Exception:  # noqa: BLE001 - not a JWT: nothing to show
        return None


def _mask(value: str) -> str:
    return "****" if len(value) <= 16 else f"{value[:10]}...{value[-4:]}  (redacted, {len(value)} characters)"


def redact_header(name: str, value: str) -> str:
    if name.lower() not in SECRET_HEADERS:
        return value
    scheme, _, rest = value.partition(" ")
    if rest and scheme.lower() in ("bearer", "basic"):
        return f"{scheme} {_mask(rest)}"
    return _mask(value)


def redact_body(raw: bytes, content_type: str | None) -> bytes:
    """Masks secret values in a JSON or form body; anything else is returned as it is."""
    if not raw:
        return raw
    ctype = (content_type or "").lower()
    try:
        if "json" in ctype or raw[:1] in (b"{", b"["):
            data = json.loads(raw)
            return json.dumps(_mask_json(data), ensure_ascii=False).encode() if _has_secret(data) else raw
        if "x-www-form-urlencoded" in ctype:
            pairs = parse_qsl(raw.decode("utf-8", "replace"), keep_blank_values=True)
            if any(k.lower() in SECRET_FIELDS for k, _ in pairs):
                return urlencode([(k, _mask(v) if k.lower() in SECRET_FIELDS else v) for k, v in pairs]).encode()
    except Exception:  # noqa: BLE001 - not parseable: leave it
        return raw
    return raw


def _has_secret(data: Any) -> bool:
    if isinstance(data, dict):
        return any(k.lower() in SECRET_FIELDS or _has_secret(v) for k, v in data.items())
    if isinstance(data, list):
        return any(_has_secret(v) for v in data)
    return False


def _mask_json(data: Any) -> Any:
    if isinstance(data, dict):
        return {k: (_mask(str(v)) if k.lower() in SECRET_FIELDS and isinstance(v, str) else _mask_json(v))
                for k, v in data.items()}
    if isinstance(data, list):
        return [_mask_json(v) for v in data]
    return data


def token_claims_of_response(raw: bytes) -> dict[str, Any] | None:
    """For a token response: the claims of the access token it hands out."""
    try:
        token = json.loads(raw).get("access_token")
    except Exception:  # noqa: BLE001
        return None
    return jwt_claims(token) if isinstance(token, str) else None


# ---------------------------------------------------------------------------------------------------------- recording
class RecordingAdapter(HTTPAdapter):
    """A requests adapter that, inside a ``run_scope``, records each request and its response before handing it on."""

    def __init__(self, target: str, *args, **kwargs):
        self.target = target
        super().__init__(*args, **kwargs)

    def send(self, request, **kwargs):
        scope = _SCOPE.get()
        if scope is None:
            return super().send(request, **kwargs)
        tags = _TAGS.get()
        body = request.body or b""
        body = body.encode("utf-8") if isinstance(body, str) else bytes(body)
        headers = Headers()
        claims = None
        for k, v in request.headers.items():
            if k.lower() == "authorization" and v.lower().startswith("bearer "):
                claims = jwt_claims(v[7:].strip())
            headers[k] = redact_header(k, v)
        call = WireCall(method=request.method, url=request.url, request_headers=headers,
                        request_body=redact_body(body, request.headers.get("Content-Type")),
                        started_at=datetime.now(timezone.utc).replace(tzinfo=None), target=self.target,
                        phase=tags.get("phase"), tool_use_id=tags.get("tool_use_id"), tool_name=tags.get("tool_name"),
                        action_key=tags.get("action_key"), auth_claims=claims)
        try:
            response = super().send(request, **kwargs)
        except Exception as e:  # noqa: BLE001 - recorded (connection refused, timeout ...), then raised as before
            call.error = f"{type(e).__name__}: {e}"[:1000]
            call.ended = time.monotonic()
            _emit(scope, call)
            raise
        call.ended = time.monotonic()
        call.status = response.status_code
        call.response_headers = Headers({k: redact_header(k, v) for k, v in response.headers.items()})
        if not kwargs.get("stream"):
            content = response.content                  # requests reads it anyway; this keeps it for the response too
            if self.target == "KEYCLOAK" and call.auth_claims is None:
                call.auth_claims = token_claims_of_response(content)
            call.response_body = redact_body(content, response.headers.get("Content-Type"))
        _emit(scope, call)
        return response


def _emit(scope: _Scope, call: WireCall) -> None:
    try:
        scope.sink(call)
    except Exception:  # noqa: BLE001 - capture never breaks a call
        log.exception("Could not record an HTTP call to %s", call.url)


def instrument_session(session, target: str) -> None:
    """Mounts the recording adapter on a requests session (http and https)."""
    adapter = RecordingAdapter(target)
    session.mount("http://", adapter)
    session.mount("https://", adapter)
