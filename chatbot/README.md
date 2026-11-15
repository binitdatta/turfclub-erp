# TurfBot — the Rollingstone Turf Club ERP assistant (Stage 9)

Python 3.12 · Flask (app factory + blueprints) · LangGraph · Claude through the Anthropic Messages API
(`langchain-anthropic`) · Keycloak PKCE sign-in · MySQL schema `chatbot` · port **8120**.

## Run it

```bash
cd chatbot
python3.12 -m venv .venv
.venv/bin/pip install -r requirements.txt
cp .env.example .env          # put your ANTHROPIC_API_KEY in it
.venv/bin/python run.py       # http://localhost:8120 landing page, /chat the chat (or: bash ../scripts/run-all.sh)
```
Needs: `database/sql/31_stage9.sql` applied, Keycloak on 8080, and the ERP services whose data you ask about.
Production: `.venv/bin/gunicorn -w 2 -k gthread --threads 8 -b 0.0.0.0:8120 --timeout 180 wsgi:app`.
Tests: `.venv/bin/python -m pytest -q` (uses a throw-away schema `chatbot_test` on the same MySQL; no API key needed).

## Pages

| Path | Who | What |
|---|---|---|
| `/` | everyone (no sign-in) | Landing page: the project, how a question is answered, an architecture diagram, the 14 modules with their tools (read live from the tool registry), security, technology and the Python dependencies (read from `requirements.txt`). |
| `/chat` | signed-in users | The chat. Sign-in sends you here. |
| `/usage` | TC_ADMIN, TC_AUDITOR | Usage & audit dashboard. |

## How it works

```
browser ──PKCE──> Keycloak (turfclub-web)            roles from the token ──┐
   │                                                                         ▼
   └─ POST /api/chat (SSE) ─> LangGraph:  agent ──tool_use──> tools ──> ERP /api/v1 (as svc-chatbot)
                                 ▲   Claude, bound to ONLY      │   role check again, log to chatbot.tool_call
                                 └──────── tool_result ─────────┘
```
* **Sign-in:** authorization code + PKCE S256 with the shared `turfclub-web` client. The code verifier and nonce
  travel inside a signed, 10-minute `state` parameter (no server or cookie storage); the ID token is verified
  against Keycloak's JWKS (issuer, audience, nonce). Sign-out ends the Keycloak session too.
* **Access:** 56 read-only tools, one ERP module each. A user is given a tool only if their roles open that module in
  the UI (`<MODULE>_VIEW` / `_MANAGE`); the audit tools need `TC_AUDITOR` or `TC_ADMIN`. The tools node checks again,
  so a tool the model was not given is refused and logged as `DENIED`. The APIs are called as `svc-chatbot`
  (`SVC_READ`) - the role filter here is what keeps answers inside the user's access.
* **Claude:** system prompt in two blocks - stable instructions with a `cache_control` breakpoint (together with the
  tool definitions, sorted, breakpoint on the last), then today's date, the user and their modules. Repeat calls in
  a tool loop and follow-up questions read the prefix from the prompt cache. Tool failures go back as
  `is_error` tool results so Claude can recover or explain. At most `MAX_TOOL_ROUNDS` tool rounds per question.
* **Streaming:** answers stream token by token (SSE); each lookup shows as a chip with rows, time, and an Excel
  download of the full rows (the model sees at most `TOOL_RESULT_MAX_ROWS` / `TOOL_RESULT_MAX_CHARS`).
* **Audit trail (MySQL `chatbot`):** every question and answer, every tool call (arguments, status, rows, full
  result) and every Messages API call (input / output / cache-write / cache-read tokens, cost). Triggers make it
  append-only. `/usage` (TC_ADMIN, TC_AUDITOR): cost by day / user / model, cache hit rate, lookups by tool,
  denied and failed calls, any transcript, Excel export.

## Try

| Sign in as | Ask |
|---|---|
| `steward` | Race card for Saturday · Results of race 1 |
| `accountant` | Outstanding payables for Prairie Feed · What does Blue Ridge Bloodstock owe us? · Cash position |
| `storekeeper` | Items below reorder point · Stock of oats by location |
| `auditor` | Who changed Blue Ridge Bloodstock's address last week? |
| `accountant` | Race card for Saturday → told racing is outside their roles |

## Settings (`.env`)
See `.env.example`. Prices are per million tokens and only drive the cost dashboard.
