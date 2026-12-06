"""Wire capture of the Claude Messages API: every HTTP exchange an AI employee makes, exactly as it travelled.

How it works - three small pieces, nothing changes about how the call behaves:

1. ``instrument(model, cfg)`` gives a ``ChatAnthropic`` model its own Anthropic SDK client whose HTTP transport is wrapped
   in a ``RecordingTransport`` (the SDK's own client, built the way LangChain builds it - same timeouts, connection
   limits and proxies).
2. The graph's agent node opens a collector around each Claude round (``collect()``); the transport appends one
   ``Exchange`` per HTTP attempt to it - the request line, headers (API key redacted), the exact body bytes, the status,
   the response headers and the response body bytes as they streamed in (a ``TeeStream`` copies each chunk while the
   SDK reads it). SDK retries (429 / 529 / 5xx) show up as attempt 2, 3 ...
3. The node stores the exchanges in ``workforce.api_exchange`` (append-only), next to the round's ``llm_usage`` row.

Outside a collector (any other HTTP call) the transport just passes the request through.

Also here, for the pages that show a stored exchange: ``parse_sse`` splits a streamed response into its events and
``assemble`` rebuilds the final message from them, exactly as the SDK does.
"""
from __future__ import annotations

import contextlib
import json
import logging
import time
from contextvars import ContextVar
from dataclasses import dataclass, field
from datetime import datetime, timezone
from typing import Any, Iterator

import httpx2                       # the HTTP library of the anthropic SDK (installed with it)

log = logging.getLogger(__name__)

REDACT = {"x-api-key", "authorization", "proxy-authorization", "cookie", "set-cookie"}

_CURRENT: ContextVar[list["Exchange"] | None] = ContextVar("workforce_api_capture", default=None)


@dataclass
class Exchange:
    """One HTTP request / response pair, as it went over the wire."""
    attempt: int
    method: str
    url: str
    request_headers: dict[str, str]
    request_body: bytes
    started_at: datetime
    started: float = field(default_factory=time.monotonic)
    ended: float | None = None
    status: int | None = None
    response_headers: dict[str, str] = field(default_factory=lambda: Headers())
    chunks: list[bytes] = field(default_factory=list)
    error: str | None = None

    @property
    def duration_ms(self) -> int | None:
        return int((self.ended - self.started) * 1000) if self.ended else None

    def response_bytes(self) -> bytes:
        """The response body as the SDK read it: decoded from whatever compression the server chose (gzip, deflate,
        br, zstd - httpx only offers, in Accept-Encoding, the ones it can decode, so its own decoders always fit)."""
        return decode_body(b"".join(self.chunks), self.response_headers.get("content-encoding"))


def decode_body(raw: bytes, content_encoding: str | None) -> bytes:
    """Undoes Content-Encoding (applied in order, so undone in reverse). Unknown or broken encodings: the raw bytes."""
    encodings = [e.strip().lower() for e in (content_encoding or "").split(",") if e.strip()]
    if not raw or not encodings:
        return raw
    original = raw
    try:
        from httpx2._decoders import SUPPORTED_DECODERS
        for enc in reversed(encodings):
            if enc == "identity":
                continue
            decoder_class = SUPPORTED_DECODERS.get(enc)
            if decoder_class is None:
                return original
            decoder = decoder_class()
            raw = _bytes(decoder.decode(raw)) + _bytes(decoder.flush())
        return raw
    except Exception:  # noqa: BLE001 - a body that will not decode is shown as it came
        log.warning("Could not decode a captured response body (Content-Encoding: %s)", content_encoding)
        return original


def _bytes(out) -> bytes:
    """httpx decoders return bytes in some versions and a generator of bytes in others (httpx2)."""
    return out if isinstance(out, (bytes, bytearray)) else b"".join(out)


class Headers(dict):
    """A plain dict (stored as JSON with the names as they travelled) whose lookups ignore case, like HTTP does."""

    def _key(self, name: str) -> str | None:
        low = str(name).lower()
        return next((k for k in dict.keys(self) if k.lower() == low), None)

    def get(self, name, default=None):
        k = self._key(name)
        return dict.__getitem__(self, k) if k is not None else default

    def __getitem__(self, name):
        k = self._key(name)
        if k is None:
            raise KeyError(name)
        return dict.__getitem__(self, k)

    def __contains__(self, name) -> bool:
        return self._key(name) is not None


def redact(name: str, value: str) -> str:
    if name.lower() not in REDACT:
        return value
    if len(value) <= 12:
        return "****"
    return value[:7] + "..." + value[-4:] + "  (redacted)"


def _headers(items) -> Headers:
    out = Headers()
    for k, v in items:
        k = k.decode("latin-1") if isinstance(k, bytes) else str(k)
        v = v.decode("latin-1") if isinstance(v, bytes) else str(v)
        existing = out._key(k)
        if existing is None:
            out[k] = redact(k, v)
        else:
            dict.__setitem__(out, existing, out[existing] + ", " + redact(k, v))
    return out


@contextlib.contextmanager
def collect() -> Iterator[list[Exchange]]:
    """Collects every HTTP exchange made inside the block (in this thread / context)."""
    sink: list[Exchange] = []
    token = _CURRENT.set(sink)
    try:
        yield sink
    finally:
        _CURRENT.reset(token)


class TeeStream(httpx2.SyncByteStream):
    """Hands the response body to the SDK chunk by chunk and keeps a copy of each chunk."""

    def __init__(self, inner, exchange: Exchange):
        self.inner = inner
        self.exchange = exchange

    def __iter__(self):
        try:
            for chunk in self.inner:
                self.exchange.chunks.append(bytes(chunk))
                self.exchange.ended = time.monotonic()
                yield chunk
        except Exception as e:  # noqa: BLE001 - recorded, then raised as before
            self.exchange.error = f"{type(e).__name__}: {e}"[:1000]
            raise

    def close(self) -> None:
        if self.exchange.ended is None:
            self.exchange.ended = time.monotonic()
        close = getattr(self.inner, "close", None)
        if close:
            close()


class RecordingTransport(httpx2.BaseTransport):
    """Wraps an httpx2 transport. Inside a ``collect()`` block it records each request and its streamed response."""

    def __init__(self, inner):
        self.inner = inner

    def handle_request(self, request):
        sink = _CURRENT.get()
        if sink is None:
            return self.inner.handle_request(request)
        body = request.read() if hasattr(request, "read") else bytes(getattr(request, "content", b"") or b"")
        ex = Exchange(attempt=len(sink) + 1, method=request.method, url=str(request.url),
                      request_headers=_headers(request.headers.raw), request_body=bytes(body or b""),
                      started_at=datetime.now(timezone.utc).replace(tzinfo=None))
        sink.append(ex)
        try:
            response = self.inner.handle_request(request)
        except Exception as e:  # noqa: BLE001 - recorded (connection refused, timeout ...), then raised as before
            ex.error = f"{type(e).__name__}: {e}"[:1000]
            ex.ended = time.monotonic()
            raise
        ex.status = response.status_code
        ex.response_headers = _headers(response.headers.raw)
        ex.ended = time.monotonic()
        return httpx2.Response(status_code=response.status_code, headers=response.headers,
                               stream=TeeStream(response.stream, ex), extensions=response.extensions, request=request)

    def close(self) -> None:
        self.inner.close()


def instrument(model: Any, cfg) -> Any:
    """Gives a ChatAnthropic model a recording SDK client. Anything else (a test double) is returned unchanged."""
    if not getattr(cfg, "CAPTURE_API", False):
        return model
    params = getattr(model, "_client_params", None)
    if not isinstance(params, dict) or "api_key" not in params:
        return model
    try:
        import anthropic
        from langchain_anthropic._client_utils import _SyncHttpxClientWrapper

        kwargs: dict[str, Any] = {"base_url": params.get("base_url") or "https://api.anthropic.com"}
        if "timeout" in params:
            kwargs["timeout"] = params["timeout"]
        proxy = getattr(model, "anthropic_proxy", None)
        if proxy:
            kwargs["proxy"] = proxy
        http_client = _SyncHttpxClientWrapper(**kwargs)
        http_client._transport = RecordingTransport(http_client._transport)
        http_client._mounts = {p: (RecordingTransport(t) if t is not None else None) for p, t in http_client._mounts.items()}
        # ChatAnthropic builds its client in a cached property: an entry in the instance __dict__ is used instead
        model.__dict__["_client"] = anthropic.Client(**params, http_client=http_client)
    except Exception:  # noqa: BLE001 - capture is a teaching aid: never stop a run because of it
        log.exception("Could not instrument the Anthropic client - this run is not captured")
    return model


# ----------------------------------------------------------------------------- reading a stored exchange

def parse_sse(text: str) -> list[dict[str, Any]]:
    """Splits a server-sent-events body into events: [{"event": name, "data": parsed JSON or text}]."""
    events = []
    for block in text.replace("\r\n", "\n").split("\n\n"):
        name, data = None, []
        for line in block.split("\n"):
            if line.startswith("event:"):
                name = line[6:].strip()
            elif line.startswith("data:"):
                data.append(line[5:].lstrip())
        if name is None and not data:
            continue
        raw = "\n".join(data)
        try:
            parsed: Any = json.loads(raw) if raw else None
        except ValueError:
            parsed = raw
        events.append({"event": name or "message", "data": parsed})
    return events


def assemble(events: list[dict[str, Any]]) -> dict[str, Any] | None:
    """Rebuilds the final message from the stream events, as the SDK does."""
    message: dict[str, Any] | None = None
    partial: dict[int, str] = {}
    for ev in events:
        d = ev.get("data")
        if not isinstance(d, dict):
            continue
        t = d.get("type")
        if t == "message_start":
            message = json.loads(json.dumps(d.get("message") or {}))
            message.setdefault("content", [])
        elif message is None:
            continue
        elif t == "content_block_start":
            i = d.get("index", len(message["content"]))
            while len(message["content"]) <= i:
                message["content"].append(None)
            message["content"][i] = json.loads(json.dumps(d.get("content_block") or {}))
        elif t == "content_block_delta":
            i, delta = d.get("index", 0), d.get("delta") or {}
            block = message["content"][i] if i < len(message["content"]) else None
            if block is None:
                continue
            kind = delta.get("type")
            if kind == "text_delta":
                block["text"] = block.get("text", "") + delta.get("text", "")
            elif kind == "input_json_delta":
                partial[i] = partial.get(i, "") + delta.get("partial_json", "")
            elif kind == "thinking_delta":
                block["thinking"] = block.get("thinking", "") + delta.get("thinking", "")
            elif kind == "signature_delta":
                block["signature"] = delta.get("signature")
        elif t == "content_block_stop":
            i = d.get("index", 0)
            if i in partial and i < len(message["content"]) and message["content"][i] is not None:
                try:
                    message["content"][i]["input"] = json.loads(partial[i]) if partial[i] else {}
                except ValueError:
                    message["content"][i]["input"] = partial[i]
        elif t == "message_delta":
            message.update({k: v for k, v in (d.get("delta") or {}).items()})
            message["usage"] = {**(message.get("usage") or {}), **(d.get("usage") or {})}
    if message is not None:
        message["content"] = [b for b in message["content"] if b is not None]
    return message
