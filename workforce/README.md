# Rollingstone Turf Club ERP - Stage 10: the AI Workforce (port 8121)

AI employees that work on the ERP around the clock, each with its own Keycloak service account and least-privilege
roles, and that hand anything the policy reserves for a person to the right manager's inbox - then carry out the
decision. Same conventions as TurfBot (`chatbot/`): Python 3.12, Flask app factory and blueprints, PKCE sign-in,
LangGraph + ChatAnthropic, PyMySQL, append-only audit tables, a usage and cost dashboard, the same light theme.

| AI employee | Works | May change (and nothing else) | Asks a person |
|---|---|---|---|
| **Rex - AI Stores Replenisher** (`ai-replenisher`) | daily 06:30 + watches stock every 15 min | `POST /api/v1/requisitions` (role `SVC_REQUISITION_CREATE`) | buyer (`PROCUREMENT_MANAGE`) above $750, odd quantities or prices |
| **Cleo - AI Collections Officer** (`ai-collections`) | weekdays 09:05 | `POST /api/v1/parties/{id}/status` (role `SVC_ACCOUNT_HOLD`) + letters | AR manager (`AR_MANAGE`) for final notices and account holds |
| **Nova - AI Raceday Steward's Aide** (`ai-steward-aide`) | daily 07:00 + watches the race cards every 30 min | `POST /api/v1/races/{raceId}/entries/{entryId}/scratch` (role `SVC_ENTRY_SCRATCH`) + trainer notices | steward (`RACING_MANAGE`) for every scratching |
| **Ava - AI Accounts Payable Clerk** (`ai-ap-clerk`) | weekdays 08:15 and 14:15 | `POST /api/v1/invoices/{id}/status` APPROVE (role `SVC_AP_INVOICE_STATUS`) + supplier queries | AP manager (`AP_MANAGE`) above $2,500, non-PO lines, possible duplicates |
| **Theo - AI Treasury Reconciler** (`ai-reconciler`) | weekdays 06:45 + watches statements every 60 min | `POST /api/v1/reconciliations/{id}/matches`, `POST /api/v1/bank-transactions/{id}/post-to-gl` (role `SVC_BANK_RECON`) | treasury manager (`TREASURY_MANAGE`) for several candidates, above $5,000, bank charges above $100 |
| **Iris - AI Membership Officer** (`ai-membership`) | weekdays 08:40 | `POST /api/v1/members/{id}/suspend` (role `SVC_MEMBER_SUSPEND`) + renewal reminders | membership manager (`MEMBERSHIP_MANAGE`) for every suspension |
| **Lena - AI Licensing Officer** (`ai-licensing`) | weekdays 08:20 | nothing - `SVC_READ` only; licence reminders | registrar (`PARTICIPANT_MANAGE`) for urgent notices to people engaged after their licence ends |
| **Felix - AI Events Coordinator** (`ai-events`) | daily 07:50 | nothing - `SVC_READ` only; team briefings and member promotions | hospitality manager (`HOSPITALITY_MANAGE`) for every message to members |

Every schedule, limit and interval is a setting: `<CODE>_<KEY>` in `.env`, e.g. `AP_CLERK_AUTO_LIMIT=1000`,
`STEWARD_AIDE_WATCH_MINUTES=15`, `RECONCILER_CRON=0 7 * * 1-5`, `EVENTS_MEMBERS_EMAIL=members@yourclub.example`. The
employee pages show the values in force.

## How a run works

```
prepare (code, no LLM) -> agent <-> tools (Claude + read tools) -> submit_proposal
   -> plan (code: AUTO / APPROVAL / SKIP) -> execute_auto (ERP as the employee)
   -> request_approvals -> await_approval [interrupt(), checkpointed in MySQL] -> apply_decisions -> report
```

* Nothing to do = no model call, no cost.
* The model only has read tools and `submit_proposal`. The policy in `employees/<name>/employee.py` validates the
  proposal against the ERP's own figures; the executor writes as the employee's service account; the ERP enforces the role.
* A paused run survives restarts; whichever process records the decision resumes it (MySQL named lock per run).
* Approvals escalate to TC_ADMIN, expire, are decided once (SQL + trigger), and can be edited before approval.

## The Claude API calls, on the wire (`/api-calls`)

For training, the workforce keeps every HTTP exchange with the Claude Messages API exactly as it travelled:

* **How it is captured** - `platform/capture.py`. `instrument(model)` gives the ChatAnthropic model its own Anthropic
  client whose httpx transport is a `RecordingTransport`: it records the request (method, URL, headers, the exact body
  bytes) and tees the streamed response chunk by chunk while LangChain reads it - nothing is buffered, delayed or
  changed. The `x-api-key` header is redacted before anything is stored. The agent node of the graph opens
  `collect()` around each `model.stream(...)` and stores what was recorded, one row per HTTP attempt (an SDK retry is
  a second row with `attempt = 2`). Capture can never fail a run: an error in it is logged and the call goes on.
* **Where it is stored** - `workforce.api_exchange` (`database/sql/34_workforce_api_capture.sql`), append-only like the
  rest of the audit (triggers refuse UPDATE and DELETE): run, employee, round, attempt, timing, method, URL, request
  headers and body, status, response headers and body (the raw server-sent events), and Anthropic's `request-id`.
* **How it is shown** - **API calls** in the menu (`app/calls/`): a list filtered by employee or run, and per call
  1. the request line and headers, 2. the anatomy of the body (settings, the cached system prompt, the tools, the
  conversation with the messages that are new since the previous call), 3. the body - *Readable* (long text in full,
  embedded JSON expanded, no escaped `\n`), *Pretty JSON* and *Raw bytes as sent*, 4. the response headers,
  5. every streamed event and the raw stream, 6. the message the SDK assembled from them. Each call can be
  downloaded as one JSON file or copied as a `curl` command (with `$ANTHROPIC_API_KEY` in place of the key). Each run
  page links its model rounds to their calls. Anyone who may see a run may see its calls.
* **Settings** - `WORKFORCE_CAPTURE_API=true|false`, `WORKFORCE_CAPTURE_MAX_BYTES` (default 5,000,000 per body).
  Without the table the app starts anyway and logs a warning naming `database/sql/34_workforce_api_capture.sql`.

## Everything on the wire: the ERP and Keycloak calls too

The same idea for every other HTTP call an AI employee makes while it works on a run:

* **How it is captured** - `platform/wire.py`. The ERP client and the Keycloak token client use `requests`; a
  `RecordingAdapter` is mounted on their sessions (`Platform.api_for`). `Engine._invoke` opens `run_scope(...)` around the
  run, so every call made inside it is stored; outside a run (the web pages) nothing is recorded. Each call is tagged
  with where it happened: every graph node runs inside `step(phase=<node>)`, a read tool inside
  `step(tool_use_id=..., tool_name=...)`, an ERP write inside `step(action_key=...)`. The watch's `prepare()` runs
  before a run exists - its calls are buffered and stored on the run it starts (phase `watch`).
* **Secrets** - `Authorization` headers (Bearer and Basic) and `access_token` / `client_secret` values in bodies are
  redacted before anything is stored. The bearer token's header and claims are kept, decoded (`auth_claims`): who called,
  as which service account, with which realm roles.
* **Where it is stored** - `workforce.http_exchange` (`database/sql/35_workforce_http_capture.sql`), append-only.
* **How it is shown** - every run page opens with **Everything on the wire**: the Claude, ERP and Keycloak calls of the
  run in the order they went out, with the step that made each one (`prepare()`, `tool price_history`,
  `executor: requisition`, `Claude round 2` ...). `/http-calls/<id>` shows one ERP or Keycloak call: why it was made
  (the tool Claude asked for, linked to the Claude call that asked and the one that got the answer; or the executor and
  the approval behind a write), the request line and query parameters, headers, the token's claims, both bodies, and
  `.json` / `.curl`. **API calls** lists all three kinds, with a filter.
* **Settings** - `WORKFORCE_CAPTURE_ERP=true|false`. Without the table the app starts anyway and logs a warning naming
  `database/sql/35_workforce_http_capture.sql`. Letters go out over SMTP, not HTTP - they are on the run page's
  **Letters** card.

## Layout

```
workforce/
  run.py, wsgi.py, requirements.txt, .env.example
  scripts/keycloak_setup.py        adds the AI clients + roles to an existing realm (idempotent)
  workforce/
    __init__.py                    create_app()
    worker.py                      python -m workforce.worker   (stand-alone 24/7 scheduler)
    config.py, db.py
    app/        auth (PKCE), home (landing), inbox (/inbox, /tasks/<id>), employees, activity (/activity, /runs/<id>),
                usage (/usage + Excel), calls (/api-calls - the captured Claude API calls), readable.py,
                templates/, static/ (workforce.css + turfbot-theme.css, img/architecture.png)
    engine/     graph.py (the LangGraph), runner.py (start / resume, checkpointer, locks), scheduler.py (APScheduler,
                leader election, escalation, sweeper), store.py, executor.py, usage.py
    platform/   keycloak.py, api.py (GET + POST per service account), tools.py (Toolbox), mailer.py,
                capture.py (records every Claude API exchange on the wire),
                wire.py (records every ERP and Keycloak call of a run)
    employees/  base.py, common.py (money, inbox / cool-down lookups, the letter pattern) and one folder per employee:
                replenisher/, collections_officer/, steward_aide/, ap_clerk/, reconciler/, membership_officer/,
                licensing_officer/, events_coordinator/  (employee.py, tools.py, prompt.md)
  tests/        82 tests: policies, the graph on MySQL with a fake Messages API and a fake ERP, every page,
                the wire capture (test_api_capture.py; test_http_capture.py runs the REAL ERP and Keycloak
                clients over HTTP against tests/fake_http_erp.py)
```

ERP changes in this stage: `procurement-service` `RequisitionApiController` (GET/POST `/api/v1/requisitions`) and
`RequisitionService.createSubmitted`; `core-service` `POST /api/v1/parties/{id}/status` and `PartyService.changeStatus`;
`finance-ar-service` `GET /api/v1/ageing/rows`; `keycloak/generate_realm.py` (roles, clients, 8121 redirect);
`database/sql/32_workforce.sql` (+ `34_workforce_api_capture.sql` and `35_workforce_http_capture.sql` for the wire capture); `scripts/run-all.sh`; `scripts/smoke-test-workforce.sh`.

ERP changes for the six later employees (thin REST controllers over the existing service methods, so every rule of
the screens applies): `racing-operations-service` `StewardsApiController` (GET `/races/{id}/runner-checks`, POST
`.../scratch`); `finance-ap-service` `InvoiceApprovalApiController` (GET `/invoices/{id}/match`, POST
`/invoices/{id}/status`); `treasury-service` `ReconciliationApiController` (GET `/reconciliations`,
`/reconciliations/{id}/worklist`, POST `/reconciliations/{id}/matches`, `/bank-transactions/{id}/post-to-gl`);
`membership-service` `MemberLifecycleApiController` (GET `/members/expiring`, `/renewals`, POST `/members/{id}/suspend`);
`keycloak/generate_realm.py` (six clients, four write roles).

## Run it

```bash
cd turfclub-erp
mysql -uroot -plocalroot < database/sql/32_workforce.sql
mvn -q -pl core-service,procurement-service,finance-ar-service,racing-operations-service,finance-ap-service,treasury-service,membership-service -am clean install -DskipTests
bash scripts/run-all.sh stop && bash scripts/run-all.sh

cd workforce
python3.12 -m venv .venv
.venv/bin/pip install -r requirements.txt
cp .env.example .env          # set ANTHROPIC_API_KEY and FLASK_SECRET_KEY
.venv/bin/python scripts/keycloak_setup.py
.venv/bin/python -m pytest -q
.venv/bin/python run.py       # http://localhost:8121
```

`run-all.sh` starts the workforce too once `workforce/.venv` exists. Then: `bash scripts/smoke-test-workforce.sh`.

Demo users (password `Passw0rd!`): `buyer` decides requisitions, `accountant` decides final notices, holds, invoice
approvals and bank matches, `steward` decides scratchings, `memberdesk` decides suspensions, `registrar` decides urgent
licence notices, `hospitality` decides member promotions, `storekeeper` watches the replenisher, `auditor` sees
everything and decides nothing, `tcadmin` switches employees on/off.

Production: `WORKFORCE_SCHEDULER=off gunicorn -w 2 -k gthread --threads 8 -b 0.0.0.0:8121 wsgi:app` plus
`python -m workforce.worker`. Leaving both schedulers on is safe too - only the leader runs jobs.

## Architecture image

Put your diagram at `workforce/app/static/img/architecture.png`; the landing page shows it in the Architecture section.


https://github.com/ersansingh/ai-solution-architecture