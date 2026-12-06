"""A local stand-in for the Anthropic Messages API (POST /v1/messages, streaming SSE), so the real ChatAnthropic
client can be exercised end to end without an API key. Each request pops the next scripted reply and is recorded."""
from __future__ import annotations

import json
import threading
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from typing import Any


def text_reply(text: str, usage: dict | None = None) -> dict:
    return {"blocks": [{"type": "text", "text": text}], "stop_reason": "end_turn", "usage": usage or {}}


def tool_reply(name: str, args: dict, tool_id: str, preamble: str | None = None, usage: dict | None = None) -> dict:
    blocks = ([{"type": "text", "text": preamble}] if preamble else []) + [{"type": "tool_use", "id": tool_id, "name": name, "input": args}]
    return {"blocks": blocks, "stop_reason": "tool_use", "usage": usage or {}}


def error_reply(status: int, error_type: str, message: str) -> dict:
    return {"error": {"status": status, "type": error_type, "message": message}}


def compress(data: bytes, encoding: str) -> bytes:
    if encoding == "gzip":
        import gzip
        return gzip.compress(data)
    if encoding == "br":
        import brotli
        return brotli.compress(data)
    raise ValueError(encoding)


class FakeAnthropic:
    def __init__(self):
        self.script: list[dict] = []
        self.requests: list[dict[str, Any]] = []
        self.counter = 0
        self.encoding: str | None = None      # "gzip" / "br": compress the stream like a real server may
        fake = self

        class Handler(BaseHTTPRequestHandler):
            def log_message(self, *args):  # quiet
                pass

            def do_POST(self):
                length = int(self.headers.get("content-length", 0))
                body = json.loads(self.rfile.read(length) or b"{}")
                fake.requests.append({"path": self.path, "headers": dict(self.headers), "body": body})
                reply = fake.script.pop(0) if fake.script else text_reply("(no scripted reply)")
                if "error" in reply:
                    err = reply["error"]
                    payload = json.dumps({"type": "error", "error": {"type": err["type"], "message": err["message"]}}).encode()
                    self.send_response(err["status"])
                    self.send_header("content-type", "application/json")
                    self.send_header("content-length", str(len(payload)))
                    self.end_headers()
                    self.wfile.write(payload)
                    return
                fake.counter += 1
                stream = b"".join(f"event: {event}\ndata: {json.dumps(data)}\n\n".encode()
                                  for event, data in fake.events(reply, body.get("model", "fake")))
                if fake.encoding:
                    stream = compress(stream, fake.encoding)
                self.send_response(200)
                self.send_header("Content-Type", "text/event-stream")      # capitalised, as real servers may send them
                self.send_header("Request-Id", f"req_fake_{fake.counter}")
                if fake.encoding:
                    self.send_header("Content-Encoding", fake.encoding)
                self.send_header("Content-Length", str(len(stream)))
                self.end_headers()
                self.wfile.write(stream)
                self.wfile.flush()

        self.server = ThreadingHTTPServer(("127.0.0.1", 0), Handler)
        self.url = f"http://127.0.0.1:{self.server.server_address[1]}"
        self.thread = threading.Thread(target=self.server.serve_forever, daemon=True)

    def __enter__(self):
        self.thread.start()
        return self

    def __exit__(self, *exc):
        self.server.shutdown()

    def events(self, reply: dict, model: str):
        u = {"input_tokens": 50, "cache_creation_input_tokens": 0, "cache_read_input_tokens": 0, "output_tokens": 1}
        u.update(reply.get("usage") or {})
        yield "message_start", {"type": "message_start", "message": {
            "id": f"msg_fake_{self.counter}", "type": "message", "role": "assistant", "model": model, "content": [],
            "stop_reason": None, "stop_sequence": None,
            "usage": {k: u[k] for k in ("input_tokens", "cache_creation_input_tokens", "cache_read_input_tokens")} | {"output_tokens": 1}}}
        for i, b in enumerate(reply["blocks"]):
            if b["type"] == "text":
                yield "content_block_start", {"type": "content_block_start", "index": i, "content_block": {"type": "text", "text": ""}}
                words = b["text"].split(" ")
                for j, w in enumerate(words):
                    yield "content_block_delta", {"type": "content_block_delta", "index": i,
                                                  "delta": {"type": "text_delta", "text": w + (" " if j < len(words) - 1 else "")}}
            else:
                yield "content_block_start", {"type": "content_block_start", "index": i,
                                              "content_block": {"type": "tool_use", "id": b["id"], "name": b["name"], "input": {}}}
                raw = json.dumps(b["input"])
                for k in range(0, len(raw), 7):
                    yield "content_block_delta", {"type": "content_block_delta", "index": i,
                                                  "delta": {"type": "input_json_delta", "partial_json": raw[k:k + 7]}}
            yield "content_block_stop", {"type": "content_block_stop", "index": i}
        yield "message_delta", {"type": "message_delta", "delta": {"stop_reason": reply["stop_reason"], "stop_sequence": None},
                                # like the live API: message_delta carries the cumulative usage, including the cache split
                                "usage": {"input_tokens": u["input_tokens"], "output_tokens": u["output_tokens"],
                                          "cache_creation_input_tokens": u["cache_creation_input_tokens"],
                                          "cache_read_input_tokens": u["cache_read_input_tokens"],
                                          "cache_creation": {"ephemeral_5m_input_tokens": u["cache_creation_input_tokens"],
                                                             "ephemeral_1h_input_tokens": 0}}}
        yield "message_stop", {"type": "message_stop"}
